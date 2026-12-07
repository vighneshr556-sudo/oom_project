package service;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.GeneralSecurityException;
import java.util.Objects;
import java.util.Optional;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** NFR 7.1: verifies the configured administrator password and issues process-local sessions. */
public final class AdminAuthenticator {
    private final byte[] salt = new byte[16];
    private final byte[] expectedHash;

    public AdminAuthenticator(char[] password) {
        if (password.length == 0) {
            throw new IllegalArgumentException("Administrator password is required.");
        }
        new SecureRandom().nextBytes(salt);
        expectedHash = hash(password);
    }

    public Optional<AdminSession> login(String username, char[] password) {
        if (!"admin".equals(username) || !MessageDigest.isEqual(expectedHash, hash(password))) {
            return Optional.empty();
        }
        return Optional.of(new AdminSession(this));
    }

    public void logout(AdminSession session) {
        if (session != null && session.issuer == this) {
            session.active = false;
        }
    }

    public void requireAdmin(AdminSession session) {
        if (session == null || session.issuer != this || !session.active) {
            throw new SecurityException("Sign in as admin to access this operation.");
        }
    }

    private byte[] hash(char[] password) {
        PBEKeySpec key = new PBEKeySpec(Objects.requireNonNull(password), salt, 120_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("JDK password hashing is unavailable.", error);
        } finally {
            key.clearPassword();
        }
    }

    public static final class AdminSession {
        private final AdminAuthenticator issuer;
        private volatile boolean active = true;

        private AdminSession(AdminAuthenticator issuer) {
            this.issuer = issuer;
        }
    }
}
