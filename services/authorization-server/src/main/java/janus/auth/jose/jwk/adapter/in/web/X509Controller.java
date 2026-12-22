package janus.auth.jose.jwk.adapter.in.web;


import janus.auth.jose.jwk.application.port.usecase.JwksUseCase;
import janus.auth.jose.jwk.common.PemUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(X509Controller.PATH)
@RequiredArgsConstructor
public class X509Controller {

    public static final String PATH = "/certs";

    private final JwksUseCase jwksService;

    public static final String APPLICATION_X509 = "application/pem-certificate-chain";

    @GetMapping(
            value = "/{kid}.pem",
            produces = APPLICATION_X509
    )
    public String getCertificate(@PathVariable String kid){
        var certificate = jwksService.getCertificate(kid);

        return PemUtils.encodeCertificate(certificate);
    }

}
