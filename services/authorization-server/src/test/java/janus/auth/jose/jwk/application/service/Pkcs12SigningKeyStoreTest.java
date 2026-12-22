package janus.auth.jose.jwk.application.service;

import janus.auth.jose.jwk.domain.exception.SigningKeyStoreException;
import janus.auth.jose.jwk.domain.type.Curve;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;

import static org.junit.jupiter.api.Assertions.*;

public class Pkcs12SigningKeyStoreTest {

    private static final String TEST_PASSWORD = "test-password";
    private static final String TEST_ALIAS = "test-signing-key";
    private static final String KEYSTORE_TYPE = "PKCS12";
    private static final String MISSING_KEYSTORE_MESSAGE_PREFIX = "Signing keystore is missing at ";
    private static final String PROVISIONING_INSTRUCTION = "; run --provision-signing-keys before starting Janus";

    private static KeyPair keyPair;
    private static X509Certificate certificate;

    @TempDir
    private Path tempDirectory;

    private Path keyStorePath;
    private Pkcs12SigningKeyStore signingKeyStore;

    @BeforeAll
    static void createSigningKeyFixture() {
        keyPair = SigningKeyPairGenerator.generateEcKeyPair(Curve.P256);
        certificate = new X509CertificateIssuer().issueSelfSigned(
                keyPair,
                "SHA256withECDSA"
        );
    }

    @BeforeEach
    void setUp() throws GeneralSecurityException, IOException {
        keyStorePath = tempDirectory.resolve("signing-keys.p12");
        var emptyKeyStore = KeyStore.getInstance(KEYSTORE_TYPE);
        var password = TEST_PASSWORD.toCharArray();
        emptyKeyStore.load(null, password);
        try (var output = Files.newOutputStream(keyStorePath)) {
            emptyKeyStore.store(output, password);
        }
        signingKeyStore = new Pkcs12SigningKeyStore(
                TEST_PASSWORD,
                keyStorePath.toString()
        );
    }

    @Test
    void testWhenKeyStoreEmpty_thenAliasAndCertificateNotFound() {
        assertFalse(signingKeyStore.containsAlias(TEST_ALIAS));
        assertTrue(signingKeyStore.findCertificate(TEST_ALIAS).isEmpty());
    }

    @Test
    void testWhenKeyStoreMissing_thenThrowWithoutCreatingFile() throws IOException {
        Files.delete(keyStorePath);
        var expectedMessage = MISSING_KEYSTORE_MESSAGE_PREFIX + keyStorePath + PROVISIONING_INSTRUCTION;

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> signingKeyStore.getPrivateKey(TEST_ALIAS)
        );

        assertEquals(expectedMessage, exception.getMessage());
        assertFalse(Files.exists(keyStorePath));
    }

    @Test
    void testWhenPrivateKeyStored_thenPersistAndReloadEntry()
            throws CertificateEncodingException, IOException {
        Files.delete(keyStorePath);
        signingKeyStore.storePrivateKey(
                TEST_ALIAS,
                keyPair.getPrivate(),
                certificate
        );

        var reloadedKeyStore = new Pkcs12SigningKeyStore(
                TEST_PASSWORD,
                keyStorePath.toString()
        );

        assertTrue(reloadedKeyStore.containsAlias(TEST_ALIAS));
        assertArrayEquals(
                keyPair.getPrivate().getEncoded(),
                reloadedKeyStore.getPrivateKey(TEST_ALIAS).getEncoded()
        );
        assertArrayEquals(
                certificate.getEncoded(),
                reloadedKeyStore.getCertificate(TEST_ALIAS).getEncoded()
        );
    }

    @Test
    void testWhenAliasAlreadyExists_thenThrow() {
        signingKeyStore.storePrivateKey(
                TEST_ALIAS,
                keyPair.getPrivate(),
                certificate
        );
        var expectedMessage = "Key already exists: " + TEST_ALIAS;
        var privateKey = keyPair.getPrivate();

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> signingKeyStore.storePrivateKey(
                        TEST_ALIAS,
                        privateKey,
                        certificate
                )
        );

        assertEquals(expectedMessage, exception.getMessage());
    }

    @Test
    void testWhenCertificateMissing_thenThrow() {
        var expectedMessage = "Signing certificate not found: " + TEST_ALIAS;

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> signingKeyStore.getCertificate(TEST_ALIAS)
        );

        assertEquals(expectedMessage, exception.getMessage());
    }

    @Test
    void testWhenPrivateKeyMissing_thenThrow() {
        var expectedMessage = "Entry is not a private key: " + TEST_ALIAS;

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> signingKeyStore.getPrivateKey(TEST_ALIAS)
        );

        assertEquals(expectedMessage, exception.getMessage());
    }

    @Test
    void testWhenKeyStorePasswordIncorrect_thenWrapLoadException() {
        signingKeyStore.storePrivateKey(
                TEST_ALIAS,
                keyPair.getPrivate(),
                certificate
        );
        var keyStoreWithWrongPassword = new Pkcs12SigningKeyStore(
                "wrong-password",
                keyStorePath.toString()
        );
        var expectedMessage = "Could not load signing keystore";

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> keyStoreWithWrongPassword.containsAlias(TEST_ALIAS)
        );

        assertEquals(expectedMessage, exception.getMessage());
        assertInstanceOf(IOException.class, exception.getCause());
    }

    @Test
    void testWhenKeyStorePathIsDirectory_thenThrow() {
        var keyStoreWithDirectoryPath = new Pkcs12SigningKeyStore(
                TEST_PASSWORD,
                tempDirectory.toString()
        );
        var expectedMessage = MISSING_KEYSTORE_MESSAGE_PREFIX + tempDirectory + PROVISIONING_INSTRUCTION;
        var privateKey = keyPair.getPrivate();

        var exception = assertThrows(
                SigningKeyStoreException.class,
                () -> keyStoreWithDirectoryPath.storePrivateKey(
                        TEST_ALIAS,
                        privateKey,
                        certificate
                )
        );

        assertEquals(expectedMessage, exception.getMessage());
    }
}
