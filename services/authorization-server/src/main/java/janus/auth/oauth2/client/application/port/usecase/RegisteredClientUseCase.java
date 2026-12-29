package janus.auth.oauth2.client.application.port.usecase;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientCreateInput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientMetadataOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientUpdateInput;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Application port for the dynamic client registration operation.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc7591#section-3.1">RFC 7591, Section 3.1</a>
 */
public interface RegisteredClientUseCase {
    RegisteredClientOutput registerClient(RegisteredClientCreateInput input);

    Page<RegisteredClientMetadataOutput> getClients(Pageable pageable);

    RegisteredClientMetadataOutput getClient(String clientId);

    RegisteredClientMetadataOutput updateClient(String clientId, RegisteredClientUpdateInput input);
}
