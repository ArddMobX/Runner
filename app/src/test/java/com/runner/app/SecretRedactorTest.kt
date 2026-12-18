package com.runner.app

import com.runner.app.util.SecretRedactor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {

    @Test
    fun masksProviderKeys() {
        val text = "key=sk-or-v1-1234567890abcdef and groq=gsk_1234567890abcdefghi " +
                "gemini=AIzaSyA1234567890abcdefghijklmnop"
        val redacted = SecretRedactor.redact(text)
        assertFalse(redacted.contains("sk-or-v1-1234567890abcdef"))
        assertFalse(redacted.contains("gsk_1234567890abcdefghi"))
        assertFalse(redacted.contains("AIzaSyA1234567890abcdefghijklmnop"))
    }

    @Test
    fun masksAuthorizationHeaders() {
        val text = "Authorization: Bearer abcdefghijklmnopqrstuvwxyz\nX-Api-Key: secret123"
        val redacted = SecretRedactor.redact(text)
        assertFalse(redacted.contains("abcdefghijklmnopqrstuvwxyz"))
        assertFalse(redacted.contains("secret123"))
        assertTrue(redacted.contains("Authorization: ***"))
    }

    @Test
    fun keepsOrdinaryText() {
        val text = "Проверка соединения прошла за 120 мс."
        assertTrue(SecretRedactor.redact(text) == text)
    }

    @Test
    fun masksJsonQuotedSecretsAndExtraProviderPrefixes() {
        val json = """{"api_key": "my_super_secret_123", "password": "pass-value-99", "token": "tok_abc12345"}"""
        val redactedJson = SecretRedactor.redact(json)
        assertFalse(redactedJson.contains("my_super_secret_123"))
        assertFalse(redactedJson.contains("pass-value-99"))
        assertFalse(redactedJson.contains("tok_abc12345"))

        val tokens = "tvly-1234567890abcdef123456 ghp_1234567890abcdefghijklmnop1234567890 hf_1234567890abcdefghijklmno"
        val redactedTokens = SecretRedactor.redact(tokens)
        assertFalse(redactedTokens.contains("tvly-1234567890"))
        assertFalse(redactedTokens.contains("ghp_1234567890"))
        assertFalse(redactedTokens.contains("hf_1234567890"))

        val bearer = "Bearer abc+def/ghi==1234567890"
        val redactedBearer = SecretRedactor.redact(bearer)
        assertFalse(redactedBearer.contains("abc+def/ghi==1234567890"))
    }
}
