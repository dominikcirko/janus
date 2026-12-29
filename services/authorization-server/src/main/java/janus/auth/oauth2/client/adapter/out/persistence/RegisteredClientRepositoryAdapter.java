package janus.auth.oauth2.client.adapter.out.persistence;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.adapter.out.persistence.mapper.RegisteredClientPersistenceMapper;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class RegisteredClientRepositoryAdapter implements RegisteredClientRepository {

    private static final String CLIENT_ID = "clientId";
    private static final Set<String> SORTABLE_FIELDS = Set.of(CLIENT_ID, "clientName", "type", "status");
    private static final Sort DEFAULT_CLIENT_ORDER = Sort.by("clientName", CLIENT_ID);

    private final JpaRegisteredClientRepository repo;
    private final RegisteredClientPersistenceMapper mapper;

    @Override
    public RegisteredClient save(RegisteredClient client) {
        var entity = mapper.toEntity(client);
        var savedEntity = repo.save(entity);

        return mapper.toClient(savedEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RegisteredClient> findByClientId(String clientId) {
        return repo.findByClientId(clientId)
                .map(mapper::toClient);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RegisteredClient> findAll(Pageable pageable) {
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Client page offset exceeds the supported range");
        }
        var sort = pageable.getSortOr(DEFAULT_CLIENT_ORDER);
        for (var order : sort) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new InvalidRequestException("Unsupported client sort field: " + order.getProperty());
            }
            if (order.isIgnoreCase() && ("type".equals(order.getProperty()) || "status".equals(order.getProperty()))) {
                throw new InvalidRequestException("Case-insensitive sorting requires a text field");
            }
        }
        if (sort.getOrderFor(CLIENT_ID) == null) {
            sort = sort.and(Sort.by(CLIENT_ID));
        }
        var request = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
        return repo.findAll(request).map(mapper::toClient);
    }

    @Override
    @Transactional
    public RegisteredClient updateMetadata(RegisteredClient client) {
        var entity = repo.findByClientId(client.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("Client", CLIENT_ID, client.getClientId()));
        mapper.updateMetadata(client, entity);
        return mapper.toClient(entity);
    }
}
