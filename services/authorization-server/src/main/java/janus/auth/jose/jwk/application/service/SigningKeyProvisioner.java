package janus.auth.jose.jwk.application.service;

import janus.auth.jose.jwk.domain.exception.SigningKeyStoreException;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

/**
 * Creates keys for a fresh installation without starting the server.
 * Existing keystores are validated and left unchanged.
 */
public final class SigningKeyProvisioner {

    private static final String KEYSTORE_PATH_ENV = "JANUS_SIGNING_KEYSTORE_PATH";
    private static final String KEYSTORE_PASSWORD_ENV = "JANUS_SIGNING_KEYSTORE_PASSWORD";
    private static final Set<PosixFilePermission> KEYSTORE_PERMISSIONS = Set.of(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE
    );

    private SigningKeyProvisioner() {
    }

    /**
     * Validates and reuses an existing keystore. If none exists, a separate file
     * lock allows one provisioner to create it while others wait and recheck.
     */
    public static void provision() {
        var path = Path.of(requiredEnvironmentVariable(KEYSTORE_PATH_ENV)).toAbsolutePath();
        var password = requiredEnvironmentVariable(KEYSTORE_PASSWORD_ENV);

        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            keyManager(path, password).validateSigningKeys();
            return;
        }

        try {
            Files.createDirectories(path.getParent());
            var lockPath = path.resolveSibling(path.getFileName() + ".lock");
            try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var _ = channel.lock()) {
                if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                    keyManager(path, password).validateSigningKeys();
                    return;
                }
                createKeyStore(path, password);
            }
        } catch (IOException e) {
            throw new SigningKeyStoreException("Could not provision signing keystore", e);
        }
    }

    /**
     * Builds the keystore in a temporary directory so an incomplete file never
     * appears at the final path. After validation, restricts access to the owner
     * and moves the file into place atomically. Cleans up temporary files afterward.
     */
    private static void createKeyStore(Path path, String password) throws IOException {
        var directory = Files.createTempDirectory(path.getParent(), ".signing-keys-");
        var tempPath = directory.resolve(path.getFileName());
        try {
            var manager = keyManager(tempPath, password);
            manager.prepareSigningKeys();
            manager.validateSigningKeys();
            Files.setPosixFilePermissions(tempPath, KEYSTORE_PERMISSIONS);
            Files.move(tempPath, path, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tempPath);
            Files.deleteIfExists(directory);
        }
    }

    private static SigningKeyManager keyManager(Path path, String password) {
        return new SigningKeyManager(new Pkcs12SigningKeyStore(password, path.toString()),
                new X509CertificateIssuer());
    }

    private static String requiredEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new InvalidConfigurationException(name + " must be set");
        }
        return value;
    }
}
