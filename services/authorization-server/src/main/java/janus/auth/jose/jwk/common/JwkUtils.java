package janus.auth.jose.jwk.common;

import janus.auth.jose.jwk.domain.exception.JwkEncodingException;
import org.bouncycastle.util.BigIntegers;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Base64;

public class JwkUtils {

    private JwkUtils (){
        // utility class
    }

    // https://datatracker.ietf.org/doc/html/rfc7518#section-2
    public static String encodeBase64UrlUInt(BigInteger value) {
        if(value.signum() < 0 ){
            throw new JwkEncodingException("Base64urlUInt cannot be negative");
        }
        byte[] unsignedBytes = BigIntegers.asUnsignedByteArray(value);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(unsignedBytes);
    }

    public static String encodeCertificate(X509Certificate certificate) {
        try {
            return Base64.getEncoder()
                    .encodeToString(certificate.getEncoded());
        } catch (CertificateEncodingException e) {
            throw new JwkEncodingException("Could not encode certificate for JWK x5c", e);
        }
    }

    public static String computeX5t(X509Certificate certificate, String digestAlgorithm) {
        try {
            byte[] certificateDer = certificate.getEncoded();
            byte[] digest = MessageDigest
                    .getInstance(digestAlgorithm)
                    .digest(certificateDer);

            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new JwkEncodingException("Could not calculate certificate thumbprint using " + digestAlgorithm, e);
        }
    }

    public static String encodeEcCoordinate(BigInteger coordinate, int fieldSize) {
        if(coordinate.signum() < 0){
            throw new JwkEncodingException("EC coordinate cannot be negative");
        }

        int byteLength = (fieldSize + 7) / 8;

        var unsignedByteArr = BigIntegers
                .asUnsignedByteArray(byteLength, coordinate);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(unsignedByteArr);
    }

}
