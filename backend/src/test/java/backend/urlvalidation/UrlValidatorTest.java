package backend.urlvalidation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class UrlValidatorTest {

    private final UrlValidator validator = new UrlValidator();

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost",
            "http://127.0.0.1",
            "http://127.1",
            "http://2130706433",              // decimal form of 127.0.0.1
            "http://10.0.0.5",
            "http://172.16.0.1",
            "http://192.168.1.1",
            "http://169.254.169.254",         // cloud metadata
            "http://100.64.0.1",
            "http://0.0.0.0",
            "http://[::1]",
            "http://[::ffff:127.0.0.1]",
            "http://[fd00::1]",
            "http://[fe80::1]"
    })
    void blocksInternalAddresses(String url) {
        assertFalse(validator.validate(url).allowed(), url + " should be blocked");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "file:///etc/passwd",
            "ftp://8.8.8.8",
            "javascript:alert(1)",
            "http://user:pass@8.8.8.8",
            "http://8.8.8.8:22",
            "http://8.8.8.8:5432",
            "not a url",
            "",
            "   "
    })
    void blocksUnsafeOrInvalidUrls(String url) {
        assertFalse(validator.validate(url).allowed(), url + " should be rejected");
    }

    @Test
    void rejectsNull() {
        assertFalse(validator.validate(null).allowed());
    }

    @Test
    void rejectsVeryLongUrl() {
        String longUrl = "http://8.8.8.8/" + "a".repeat(3000);
        assertFalse(validator.validate(longUrl).allowed());
    }

    @Test
    void allowsPublicAddress() {
        assertTrue(validator.validate("http://8.8.8.8").allowed());
        assertTrue(validator.validate("https://8.8.8.8/path?x=1").allowed());
    }
}
