package janus.common.filters.testhelper;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.token.VerifiedAccessToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;

@RestController
public class AccessTokenFilterTestEndpoints {

    public static final String PATH = "/test-access-token";
    public static final String VERIFIED_TOKEN_ENDPOINT = PATH + "/verified";
    public static final String CONTROLLER_ERROR_ENDPOINT = PATH + "/controller-error";

    @GetMapping(VERIFIED_TOKEN_ENDPOINT)
    public VerifiedAccessToken getVerifiedToken(
            @RequestAttribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE) VerifiedAccessToken verifiedToken) {
        return verifiedToken;
    }

    @GetMapping(CONTROLLER_ERROR_ENDPOINT)
    public void rejectRequest() {
        throw new InvalidRequestException("Controller rejected request");
    }
}
