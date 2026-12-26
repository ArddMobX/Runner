"""
Isolated Python execution harness running inside Runner's :sandbox Android process.
"""

import contextlib
import importlib
import io
import json
import os
import platform
import sys
import time
import traceback

BUILTIN_PACKAGES = [
    ("pillow", "PIL", "Images (PNG/JPG/WebP)"),
    ("matplotlib", "matplotlib", "Charts & plots"),
    ("numpy", "numpy", "Numeric arrays"),
    ("openpyxl", "openpyxl", "Excel (.xlsx)"),
    ("pypdf", "pypdf", "PDF reading & merging"),
    ("beautifulsoup4", "bs4", "HTML/XML parsing"),
    ("requests", "requests", "HTTP client"),
    ("pyyaml", "yaml", "YAML config"),
    ("tabulate", "tabulate", "Formatted tables"),
]


class _BoundedStringIO(io.StringIO):
    """In-memory text stream capped at max_chars to prevent OOM on noisy scripts."""

    def __init__(self, max_chars: int):
        super().__init__()
        self._max_chars = max(1024, int(max_chars))
        self._written = 0
        self.truncated = False

    def write(self, s):
        if not isinstance(s, str):
            s = str(s)
        remaining = self._max_chars - self._written
        if remaining <= 0:
            self.truncated = True
            return len(s)
        if len(s) > remaining:
            super().write(s[:remaining])
            self._written += remaining
            self.truncated = True
            return len(s)
        super().write(s)
        self._written += len(s)
        return len(s)


def get_runtime_info() -> str:
    packages = []
    for display_name, import_name, role in BUILTIN_PACKAGES:
        available = False
        version = ""
        try:
            mod = importlib.import_module(import_name)
            available = True
            version = str(getattr(mod, "__version__", "") or "")
        except Exception:
            available = False
        packages.append({
            "name": display_name,
            "importName": import_name,
            "role": role,
            "available": available,
            "version": version,
        })

    info = {
        "pythonVersion": platform.python_version(),
        "implementation": platform.python_implementation(),
        "machine": platform.machine(),
        "pid": os.getpid(),
        "packages": packages,
    }
    return json.dumps(info, ensure_ascii=False)


def execute_script(request_json: str) -> str:
    start = time.monotonic()
    try:
        req = json.loads(request_json)
    except Exception as exc:
        return json.dumps({
            "exitCode": -1,
            "stdout": "",
            "stderr": "",
            "truncated": False,
            "error": f"Invalid request JSON: {exc}",
            "durationMs": int((time.monotonic() - start) * 1000),
        }, ensure_ascii=False)

    code = str(req.get("code", ""))
    workspace_dir = str(req.get("workspaceDir", ""))
    input_dir = str(req.get("inputDir", ""))
    work_dir = str(req.get("workDir", ""))
    output_dir = str(req.get("outputDir", ""))
    tmp_dir = str(req.get("tmpDir", ""))
    max_output_chars = int(req.get("maxOutputChars", 65536))
    extra_env = req.get("env") or {}

    for directory in (workspace_dir, input_dir, work_dir, output_dir, tmp_dir):
        if directory:
            os.makedirs(directory, exist_ok=True)

    mpl_dir = os.path.join(tmp_dir, "mpl") if tmp_dir else ""
    if mpl_dir:
        os.makedirs(mpl_dir, exist_ok=True)

    stdout_buf = _BoundedStringIO(max_output_chars)
    stderr_buf = _BoundedStringIO(max_output_chars)

    prev_cwd = os.getcwd()
    prev_sys_path = list(sys.path)
    saved_env = {}
    env_updates = {
        "MPLBACKEND": "Agg",
        "PYTHONIOENCODING": "utf-8",
    }
    if mpl_dir:
        env_updates["MPLCONFIGDIR"] = mpl_dir
    if tmp_dir:
        env_updates["TMPDIR"] = tmp_dir
        env_updates["TEMP"] = tmp_dir
        env_updates["TMP"] = tmp_dir
    if work_dir:
        env_updates["HOME"] = work_dir
        env_updates["WORK_DIR"] = work_dir
    if workspace_dir:
        env_updates["WORKSPACE_DIR"] = workspace_dir
    if input_dir:
        env_updates["INPUT_DIR"] = input_dir
    if output_dir:
        env_updates["OUTPUT_DIR"] = output_dir

    if isinstance(extra_env, dict):
        for k, v in extra_env.items():
            if isinstance(k, str) and isinstance(v, str) and k.isidentifier():
                env_updates[k] = v

    for k, v in env_updates.items():
        saved_env[k] = os.environ.get(k)
        os.environ[k] = v

    exit_code = 0
    error_message = None

    try:
        if work_dir:
            os.chdir(work_dir)
            if work_dir not in sys.path:
                sys.path.insert(0, work_dir)

        exec_globals = {
            "__name__": "__main__",
            "__file__": os.path.join(work_dir, "script.py") if work_dir else "<sandbox>",
            "WORKSPACE_DIR": workspace_dir,
            "INPUT_DIR": input_dir,
            "WORK_DIR": work_dir,
            "OUTPUT_DIR": output_dir,
        }

        compiled = compile(code, exec_globals["__file__"], "exec")
        with contextlib.redirect_stdout(stdout_buf), contextlib.redirect_stderr(stderr_buf):
            exec(compiled, exec_globals, exec_globals)
    except SystemExit as exc:
        if exc.code is None:
            exit_code = 0
        elif isinstance(exc.code, int):
            exit_code = exc.code
        else:
            exit_code = 1
            stderr_buf.write(f"{exc.code}\n")
    except Exception as exc:
        exit_code = 1
        error_message = f"{type(exc).__name__}: {exc}"
        stderr_buf.write(traceback.format_exc())
    finally:
        # Close any open matplotlib figures to keep :sandbox memory flat across runs.
        if "matplotlib.pyplot" in sys.modules:
            try:
                sys.modules["matplotlib.pyplot"].close("all")
            except Exception:
                pass
        sys.path[:] = prev_sys_path
        try:
            os.chdir(prev_cwd)
        except Exception:
            pass
        for k, old_val in saved_env.items():
            if old_val is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = old_val

    duration_ms = int((time.monotonic() - start) * 1000)
    return json.dumps({
        "exitCode": exit_code,
        "stdout": stdout_buf.getvalue(),
        "stderr": stderr_buf.getvalue(),
        "truncated": stdout_buf.truncated or stderr_buf.truncated,
        "error": error_message,
        "durationMs": duration_ms,
    }, ensure_ascii=False)
