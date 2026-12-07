package janus.common.testdata;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigInteger;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

public final class JwksTestDataFactory {

    public static final URI JWKS_URI = URI.create("https://authorization.example.com/.well-known/jwks.json");
    public static final String OTHER_KID = "other-signing-key";
    public static final String KEY_TYPE_PROPERTY = "kty";
    public static final String CURVE_PROPERTY = "crv";
    public static final String ALGORITHM_PROPERTY = "alg";
    public static final String USE_PROPERTY = "use";
    public static final String OPERATIONS_PROPERTY = "key_ops";
    public static final String KEY_ID_PROPERTY = "kid";
    public static final String X_COORDINATE_PROPERTY = "x";
    public static final String Y_COORDINATE_PROPERTY = "y";
    public static final int COORDINATE_BYTES = 32;

    private static final String KEY_TYPE = "EC";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JwksTestDataFactory() {
    }

    public static KeyPair createSigningKeyPair() throws GeneralSecurityException {
        var generator = KeyPairGenerator.getInstance(KEY_TYPE);
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    public static ObjectNode createJwk(String kid, ECPublicKey key) {
        return OBJECT_MAPPER.createObjectNode()
                .put(KEY_TYPE_PROPERTY, KEY_TYPE)
                .put(CURVE_PROPERTY, "P-256")
                .put(KEY_ID_PROPERTY, kid)
                .put(X_COORDINATE_PROPERTY, encodeCoordinate(key.getW().getAffineX()))
                .put(Y_COORDINATE_PROPERTY, encodeCoordinate(key.getW().getAffineY()));
    }

    public static ObjectNode createJwks(ObjectNode... keys) {
        var response = OBJECT_MAPPER.createObjectNode();
        var array = response.putArray("keys");
        for (var key : keys) {
            array.add(key);
        }
        return response;
    }

    private static String encodeCoordinate(BigInteger coordinate) {
        byte[] raw = coordinate.toByteArray();
        byte[] bytes = new byte[COORDINATE_BYTES];
        int length = Math.min(raw.length, bytes.length);
        System.arraycopy(raw, raw.length - length, bytes, bytes.length - length, length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
