package janus.tenancy.tenant.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.service.OrganizationAccess;
import janus.tenancy.organization.testdata.OrganizationTestDataFactory;
import janus.tenancy.tenant.application.mapper.TenantMapper;
import janus.tenancy.tenant.application.port.out.TenantIssuerCacheInvalidator;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.tenant.application.port.usecase.model.Tenant;
import janus.tenancy.tenant.application.port.usecase.model.TenantCreateInput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.application.port.usecase.model.TenantOutput;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.tenant.testdata.TenantTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static janus.tenancy.tenant.testdata.TenantMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantServiceTest {

    private static final String BLANK_VALUE = " ";
    private static final String ISSUER = "https://issuer.example.test/tenants/production";

    private static final UUID TEST_ORGANIZATION_ID = OrganizationTestDataFactory.TEST_ORGANIZATION_ID;

    @Mock
    private TenantRepository tenantRepositoryMock;
    @Mock
    private OrganizationRepository organizationRepositoryMock;
    @Mock
    private OrganizationAccess organizationAccessMock;
    @Mock
    private TenantMembershipRepository tenantMembershipRepositoryMock;
    @Mock
    private TenantAccess tenantAccessMock;
    @Mock
    private TenantMapper tenantMapperMock;
    @Mock
    private TenantIssuerCacheInvalidator issuerCacheInvalidatorMock;
    @Mock
    private Tenant tenantMock;
    @Mock
    private Tenant mappedTenantMock;
    @Mock
    private Tenant savedTenantMock;
    @Mock
    private TenantOutput outputMock;

    private TenantService tenantService;

    @BeforeEach
    void setUp() {
        tenantService = new TenantService(tenantRepositoryMock, organizationRepositoryMock, organizationAccessMock,
                tenantMembershipRepositoryMock, tenantAccessMock, tenantMapperMock, issuerCacheInvalidatorMock);
    }

    @Test
    void testWhenTenantInputValid_thenSaveTenant() {
        var input = TenantTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsById(TEST_ORGANIZATION_ID)).thenReturn(true);
        when(tenantMapperMock.toTenant(TEST_ORGANIZATION_ID, input)).thenReturn(mappedTenantMock);
        when(tenantRepositoryMock.save(mappedTenantMock)).thenReturn(savedTenantMock);
        when(savedTenantMock.getId()).thenReturn(TEST_TENANT_ID);
        when(organizationAccessMock.currentUserId()).thenReturn(TEST_USER_ID);
        when(tenantMapperMock.toOutput(savedTenantMock)).thenReturn(outputMock);

        var result = tenantService.createTenant(TEST_ORGANIZATION_ID, input);

        assertSame(outputMock, result);
        var membershipCaptor = ArgumentCaptor.forClass(TenantMembership.class);
        var creationOrder = inOrder(tenantRepositoryMock, tenantMembershipRepositoryMock);
        creationOrder.verify(tenantRepositoryMock).save(mappedTenantMock);
        creationOrder.verify(tenantMembershipRepositoryMock).save(membershipCaptor.capture());
        var ownerMembership = membershipCaptor.getValue();
        assertEquals(TEST_TENANT_ID, ownerMembership.getTenantId());
        assertEquals(TEST_USER_ID, ownerMembership.getUserId());
        assertEquals(TenantRole.OWNER, ownerMembership.getRole());
        assertEquals(TenantMembershipStatus.ACTIVE, ownerMembership.getStatus());
        assertEquals(Map.of(), ownerMembership.getMetadata());
    }

    @Test
    void testWhenOrganizationIdNull_thenRejectCreation() {
        assertCreationRejected(null, TenantTestDataFactory.createValidInput());
    }

    @Test
    void testWhenTenantInputNull_thenRejectCreation() {
        assertCreationRejected(TEST_ORGANIZATION_ID, null);
    }

    @Test
    void testWhenTenantNameBlank_thenRejectCreation() {
        var input = TenantTestDataFactory.createInputWithName(BLANK_VALUE);

        assertCreationRejected(TEST_ORGANIZATION_ID, input);
    }

    @Test
    void testWhenTenantSlugBlank_thenRejectCreation() {
        var input = TenantTestDataFactory.createInputWithSlug(BLANK_VALUE);

        assertCreationRejected(TEST_ORGANIZATION_ID, input);
    }

    @Test
    void testWhenTenantEnvironmentNull_thenRejectCreation() {
        var input = TenantTestDataFactory.createInputWithEnvironment(null);

        assertCreationRejected(TEST_ORGANIZATION_ID, input);
    }

    @Test
    void testWhenTenantIssuerBlank_thenRejectCreation() {
        var input = TenantTestDataFactory.createInputWithIssuer(BLANK_VALUE);

        assertCreationRejected(TEST_ORGANIZATION_ID, input);
    }

    @Test
    void testWhenOrganizationDoesNotExist_thenRejectCreation() {
        var input = TenantTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsById(TEST_ORGANIZATION_ID)).thenReturn(false);

        assertThrows(
                ResourceNotFoundException.class,
                () -> tenantService.createTenant(TEST_ORGANIZATION_ID, input)
        );

        verifyNoInteractions(tenantRepositoryMock, tenantMapperMock);
    }

    @Test
    void testWhenTenantSlugAlreadyExists_thenRejectCreation() {
        var input = TenantTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsById(TEST_ORGANIZATION_ID)).thenReturn(true);
        when(tenantRepositoryMock.existsByOrganizationIdAndSlug(TEST_ORGANIZATION_ID, input.slug()))
                .thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> tenantService.createTenant(TEST_ORGANIZATION_ID, input)
        );

        verifyNoInteractions(tenantMapperMock);
    }

    @Test
    void testWhenTenantIssuerAlreadyExists_thenRejectCreation() {
        var input = TenantTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsById(TEST_ORGANIZATION_ID)).thenReturn(true);
        when(tenantRepositoryMock.existsByIssuer(input.issuer())).thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> tenantService.createTenant(TEST_ORGANIZATION_ID, input)
        );

        verifyNoInteractions(tenantMapperMock);
    }

    @Test
    void testWhenTenantExists_thenReturnTenant() {
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));
        when(tenantMapperMock.toOutput(tenantMock)).thenReturn(outputMock);

        var result = tenantService.getTenant(TEST_TENANT_ID);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenTenantDoesNotExist_thenRejectRequest() {
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> tenantService.getTenant(TEST_TENANT_ID));

        verifyNoInteractions(tenantMapperMock);
    }

    @Test
    void testWhenIssuerExists_thenReturnProjectionWithoutLoadingTenant() {
        when(tenantRepositoryMock.findIssuerById(TEST_TENANT_ID)).thenReturn(Optional.of(ISSUER));

        assertEquals(ISSUER, tenantService.getIssuer(TEST_TENANT_ID));

        verify(tenantRepositoryMock).findIssuerById(TEST_TENANT_ID);
        verifyNoMoreInteractions(tenantRepositoryMock);
        verifyNoInteractions(tenantMapperMock, tenantMembershipRepositoryMock, organizationRepositoryMock,
                organizationAccessMock, tenantAccessMock, issuerCacheInvalidatorMock);
    }

    @Test
    void testWhenIssuerProjectionMissing_thenRejectIssuerLookup() {
        when(tenantRepositoryMock.findIssuerById(TEST_TENANT_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> tenantService.getIssuer(TEST_TENANT_ID));

        verifyNoInteractions(tenantMapperMock, tenantMembershipRepositoryMock, organizationRepositoryMock,
                organizationAccessMock, tenantAccessMock, issuerCacheInvalidatorMock);
    }

    @Test
    void testWhenIssuerProjectionLookupFails_thenPropagateFailure() {
        var failure = new DataAccessResourceFailureException("Issuer storage is unavailable");
        when(tenantRepositoryMock.findIssuerById(TEST_TENANT_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> tenantService.getIssuer(TEST_TENANT_ID)));

        verifyNoInteractions(tenantMapperMock, tenantMembershipRepositoryMock, organizationRepositoryMock,
                organizationAccessMock, tenantAccessMock, issuerCacheInvalidatorMock);
    }

    @Test
    void testWhenTenantsExist_thenReturnTenants() {
        when(tenantRepositoryMock.findAllByOrganizationId(TEST_ORGANIZATION_ID))
                .thenReturn(List.of(tenantMock));
        when(tenantMapperMock.toOutput(tenantMock)).thenReturn(outputMock);

        var result = tenantService.getTenants(TEST_ORGANIZATION_ID);

        assertEquals(List.of(outputMock), result);
    }

    @Test
    void testWhenTenantUpdateValid_thenSaveUpdatedTenant() {
        var input = TenantTestDataFactory.createValidUpdateInput();
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));
        when(tenantMock.getSlug()).thenReturn(TenantTestDataFactory.createValidInput().slug());
        when(tenantMock.getOrganizationId()).thenReturn(TEST_ORGANIZATION_ID);
        when(tenantMapperMock.toUpdatedTenant(tenantMock, input)).thenReturn(mappedTenantMock);
        when(tenantRepositoryMock.save(mappedTenantMock)).thenReturn(savedTenantMock);
        when(tenantMapperMock.toOutput(savedTenantMock)).thenReturn(outputMock);

        var result = tenantService.updateTenant(TEST_TENANT_ID, input);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenTenantUpdateInputNull_thenRejectUpdate() {
        assertThrows(InvalidRequestException.class, () -> tenantService.updateTenant(TEST_TENANT_ID, null));

        verifyNoInteractions(tenantRepositoryMock, tenantMapperMock);
    }

    @Test
    void testWhenUpdatedTenantSlugAlreadyExists_thenRejectUpdate() {
        var input = TenantTestDataFactory.createValidUpdateInput();
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));
        when(tenantMock.getSlug()).thenReturn(TenantTestDataFactory.createValidInput().slug());
        when(tenantMock.getOrganizationId()).thenReturn(TEST_ORGANIZATION_ID);
        when(tenantRepositoryMock.existsByOrganizationIdAndSlug(TEST_ORGANIZATION_ID, input.slug()))
                .thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> tenantService.updateTenant(TEST_TENANT_ID, input)
        );

        verifyNoInteractions(tenantMapperMock);
    }

    @Test
    void testWhenTenantStatusValid_thenSaveChangedStatus() {
        when(tenantRepositoryMock.findById(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));
        when(tenantMapperMock.withUpdatedStatus(tenantMock, TenantStatus.SUSPENDED))
                .thenReturn(mappedTenantMock);
        when(tenantRepositoryMock.save(mappedTenantMock)).thenReturn(savedTenantMock);
        when(tenantMapperMock.toOutput(savedTenantMock)).thenReturn(outputMock);

        var result = tenantService.changeTenantStatus(TEST_TENANT_ID, TenantStatus.SUSPENDED);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenTenantStatusNull_thenRejectStatusChange() {
        assertThrows(
                InvalidRequestException.class,
                () -> tenantService.changeTenantStatus(TEST_TENANT_ID, null)
        );

        verifyNoInteractions(tenantRepositoryMock, tenantMapperMock);
    }

    @Test
    void testWhenTenantExists_thenDeleteTenant() {
        when(tenantRepositoryMock.findByIdForUpdate(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));

        tenantService.deleteTenant(TEST_TENANT_ID);

        var deletionOrder = inOrder(tenantRepositoryMock, tenantAccessMock, issuerCacheInvalidatorMock);
        deletionOrder.verify(tenantRepositoryMock).findByIdForUpdate(TEST_TENANT_ID);
        deletionOrder.verify(tenantAccessMock).requireOwner(TEST_TENANT_ID);
        deletionOrder.verify(tenantRepositoryMock).deleteById(TEST_TENANT_ID);
        deletionOrder.verify(issuerCacheInvalidatorMock).invalidate(TEST_TENANT_ID);
    }

    @Test
    void testWhenCallerIsNotOwner_thenRejectDeletion() {
        when(tenantRepositoryMock.findByIdForUpdate(TEST_TENANT_ID)).thenReturn(Optional.of(tenantMock));
        doThrow(ForbiddenException.class).when(tenantAccessMock).requireOwner(TEST_TENANT_ID);

        assertThrows(ForbiddenException.class, () -> tenantService.deleteTenant(TEST_TENANT_ID));

        verify(tenantRepositoryMock, never()).deleteById(TEST_TENANT_ID);
        verifyNoInteractions(issuerCacheInvalidatorMock);
    }

    private void assertCreationRejected(UUID organizationId, TenantCreateInput input) {
        assertThrows(InvalidRequestException.class, () -> tenantService.createTenant(organizationId, input));
        verifyNoInteractions(tenantRepositoryMock, organizationRepositoryMock, tenantMapperMock);
    }
}
