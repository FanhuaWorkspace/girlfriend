package moe.fanhua.girlfriend.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes());

    @Test
    void roundTrip() {
        AesGcmCipher cipher = new AesGcmCipher(KEY);
        String secret = "sk-test-1234567890";
        String encrypted = cipher.encrypt(secret);

        assertThat(encrypted).isNotEqualTo(secret);
        assertThat(cipher.decrypt(encrypted)).isEqualTo(secret);
    }

    @Test
    void sameInputProducesDifferentCiphertext() {
        AesGcmCipher cipher = new AesGcmCipher(KEY);
        assertThat(cipher.encrypt("abc")).isNotEqualTo(cipher.encrypt("abc"));
    }

    @Test
    void wrongKeyCannotDecrypt() {
        AesGcmCipher a = new AesGcmCipher(KEY);
        AesGcmCipher b = new AesGcmCipher(
                Base64.getEncoder().encodeToString("ffffffffffffffffffffffffffffffff".getBytes()));

        String encrypted = a.encrypt("secret");
        assertThatThrownBy(() -> b.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void tamperedCiphertextIsRejected() {
        AesGcmCipher cipher = new AesGcmCipher(KEY);
        String encrypted = cipher.encrypt("secret");
        String tampered = encrypted.substring(0, encrypted.length() - 4) + "AAAA";
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsInvalidKeyLength() {
        assertThatThrownBy(() -> new AesGcmCipher(new byte[]{1, 2, 3}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
