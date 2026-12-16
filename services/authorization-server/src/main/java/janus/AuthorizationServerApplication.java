package janus;

import janus.auth.jose.jwk.application.service.SigningKeyProvisioner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AuthorizationServerApplication {

	private static final String PROVISION_SIGNING_KEYS = "--provision-signing-keys";

	public static void main(String[] args) {
		if (args.length == 1 && PROVISION_SIGNING_KEYS.equals(args[0])) {
			SigningKeyProvisioner.provision();
			return;
		}
		SpringApplication.run(AuthorizationServerApplication.class, args);
	}

}
