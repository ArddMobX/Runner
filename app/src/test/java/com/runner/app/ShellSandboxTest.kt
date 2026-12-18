package com.runner.app

import com.runner.app.tools.ToolDispatcher
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Относительные удаления и данные приложений.
 *
 * Раньше shellDataRefusal проверял только токены с ведущим '/', поэтому
 * `rm -rf *` и `find . -delete` проходили мимо абсолютных запретов.
 */
class ShellSandboxTest {

    @Test
    fun relativeDeleteAllIsRefused() {
        val refusal = ToolDispatcher.shellPreRefusal("rm -rf *", allowRootShell = false)
        assertNotNull(refusal)
        assertTrue(refusal!!.contains("текущем каталоге"))
    }

    @Test
    fun findDotDeleteIsRefused() {
        assertNotNull(ToolDispatcher.shellPreRefusal("find . -delete", allowRootShell = false))
    }

    @Test
    fun parentTraversalIsRefused() {
        assertNotNull(ToolDispatcher.shellPreRefusal("rm -rf ../backup", allowRootShell = false))
    }

    @Test
    fun namedRelativeFolderIsAllowed() {
        assertNull(ToolDispatcher.shellPreRefusal("rm -rf build", allowRootShell = false))
    }

    @Test
    fun appDataRemainsForbidden() {
        assertNotNull(
            ToolDispatcher.shellPreRefusal(
                "rm -rf /data/data/com.example/databases",
                allowRootShell = false
            )
        )
        assertNull(
            ToolDispatcher.shellPreRefusal(
                "rm -rf /data/data/com.example/cache",
                allowRootShell = false
            )
        )
    }

    @Test
    fun obfuscatedRootAndForbiddenCommandsAreRefused() {
        assertNotNull(ToolDispatcher.shellPreRefusal("\"su\" -c id", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("env su -c id", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("timeout 5 su -c id", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("busybox su", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("pm -u 0 clear com.example", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("cmd package --user 0 uninstall com.example", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("dd if=/dev/zero > /dev/block/sda", allowRootShell = false))
    }

    @Test
    fun chainedRelativeDeleteAllAndTrashAccessAreRefused() {
        assertNotNull(ToolDispatcher.shellPreRefusal("cd /sdcard/Download && rm -rf *", allowRootShell = false))
        assertNotNull(ToolDispatcher.shellPreRefusal("rm -rf /storage/emulated/0/.runner-trash", allowRootShell = false))
    }

    @Test
    fun sandboxBlocksTraversalGlobsQuotesAndExternalPaths() {
        assertNotNull(ToolDispatcher.shellRefusal("cd ../..", allowOutsideStorage = false, allowRootShell = false))
        assertNotNull(ToolDispatcher.shellRefusal("cat /d\"a\"ta/data/com.runner.app/shared_prefs/a.xml", allowOutsideStorage = false, allowRootShell = false))
        assertNotNull(ToolDispatcher.shellRefusal("ls /d?ta/data/com.runner.app", allowOutsideStorage = false, allowRootShell = false))
        assertNotNull(ToolDispatcher.shellRefusal("cat /etc/hosts", allowOutsideStorage = false, allowRootShell = false))
        assertNotNull(ToolDispatcher.shellRefusal("ls /storage/1234-5678/DCIM", allowOutsideStorage = false, allowRootShell = false))
        assertNull(ToolDispatcher.shellRefusal("ls /storage/emulated/0/Download", allowOutsideStorage = false, allowRootShell = false))
    }
}
