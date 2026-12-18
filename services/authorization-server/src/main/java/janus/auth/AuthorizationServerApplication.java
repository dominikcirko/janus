package janus.auth;

import janus.auth.jose.jwk.application.service.SigningKeyProvisioner;
import janus.messaging.events.registry.EventSchemaRegistration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.Arrays;

@SpringBootApplication
public class AuthorizationServerApplication {

	private static final String PROVISION_SIGNING_KEYS = "--provision-signing-keys";
	private static final String REGISTER_EVENT_SCHEMAS = "--register-event-schemas";

	public static void main(String[] args) {
		var arguments = Arrays.asList(args);
		boolean provisionSigningKeys = arguments.contains(PROVISION_SIGNING_KEYS);
		boolean registerEventSchemas = arguments.contains(REGISTER_EVENT_SCHEMAS);

		if (provisionSigningKeys) {
			SigningKeyProvisioner.provision();
		}
		if (registerEventSchemas) {
			EventSchemaRegistration.register();
		}
		/**
		 * The setup flags reuse this JAR to prepare signing keys or register schemas, then exit.
		 * This lets setup jobs finish before the server starts.
		 */
		if (!provisionSigningKeys && !registerEventSchemas) {
			SpringApplication.run(AuthorizationServerApplication.class, args);
		}
	}

}
