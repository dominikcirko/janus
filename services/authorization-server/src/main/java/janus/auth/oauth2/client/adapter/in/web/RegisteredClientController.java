package janus.auth.oauth2.client.adapter.in.web;

import jakarta.validation.Valid;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientRequest;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientResponse;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientMetadataResponse;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientUpdateRequest;
import janus.auth.oauth2.client.adapter.in.web.mapper.RegisteredClientWebMapper;
import janus.auth.oauth2.client.application.port.usecase.RegisteredClientUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the OAuth dynamic client registration endpoint, which must be deployed over TLS.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc7591#section-3">RFC 7591, Section 3</a>
 */
@RestController
@RequestMapping(RegisteredClientController.PATH)
@RequiredArgsConstructor
public class RegisteredClientController {

    public static final String PATH = "/api/{version}/clients";

    private final RegisteredClientUseCase registeredClientUseCase;
    private final RegisteredClientWebMapper registeredClientWebMapper;

    /**
     * Accepts registration metadata and returns the registered client with HTTP 201.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7591#section-3.1">RFC 7591, Section 3.1</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7591#section-3.2.1">RFC 7591, Section 3.2.1</a>
     */
    @PostMapping(
            version = "1+",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<RegisteredClientResponse> registerClient(
        @Valid @RequestBody RegisteredClientRequest request) {
        var input = registeredClientWebMapper.toInput(request);
        var output = registeredClientUseCase.registerClient(input);
        var response = registeredClientWebMapper.toResponse(output);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping(version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PagedModel<RegisteredClientMetadataResponse>> getClients(Pageable pageable) {
        var page = registeredClientUseCase.getClients(pageable).map(registeredClientWebMapper::toMetadataResponse);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PagedModel<>(page));
    }

    @GetMapping(value = "/{clientId}", version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RegisteredClientMetadataResponse> getClient(@PathVariable String clientId) {
        var client = registeredClientUseCase.getClient(clientId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(registeredClientWebMapper.toMetadataResponse(client));
    }

    @PutMapping(value = "/{clientId}", version = "1+", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RegisteredClientMetadataResponse> updateClient(
            @PathVariable String clientId, @Valid @RequestBody RegisteredClientUpdateRequest request) {
        var client = registeredClientUseCase.updateClient(clientId, registeredClientWebMapper.toInput(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(registeredClientWebMapper.toMetadataResponse(client));
    }
}
