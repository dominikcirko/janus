package janus.auth;

import janus.auth.jose.jwk.application.service.SigningKeyProvisioner;
import janus.common.events.registry.EventSchemaRegistration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AuthorizationServerApplication {

	private static final String PROVISION_SIGNING_KEYS = "--provision-signing-keys";
	private static final String REGISTER_EVENT_SCHEMAS = "--register-event-schemas";

	public static void main(String[] args) {
		if (args.length == 1 && PROVISION_SIGNING_KEYS.equals(args[0])) {
			SigningKeyProvisioner.provision();
			return;
		}
		if (args.length == 1 && REGISTER_EVENT_SCHEMAS.equals(args[0])) {
			EventSchemaRegistration.register();
			return;
		}
		SpringApplication.run(AuthorizationServerApplication.class, args);
	}

}
