package janus.auth.oauth2.client.application.port.out;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface RegisteredClientRepository {
    RegisteredClient save(RegisteredClient client);
    Optional<RegisteredClient> findByClientId(String clientId);
    Page<RegisteredClient> findAll(Pageable pageable);
    RegisteredClient updateMetadata(RegisteredClient client);
}
