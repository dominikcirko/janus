package janus.tenancy.organization.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.tenancy.organization.application.mapper.OrganizationMapper;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.model.Organization;
import janus.tenancy.organization.application.port.usecase.model.OrganizationCreateInput;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.application.port.usecase.model.OrganizationOutput;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.organization.testdata.OrganizationTestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static janus.tenancy.organization.testdata.OrganizationMembershipTestDataFactory.TEST_USER_ID;
import static janus.tenancy.organization.testdata.OrganizationTestDataFactory.TEST_ORGANIZATION_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class OrganizationServiceTest {

    private static final String BLANK_VALUE = " ";

    @Mock
    private OrganizationRepository organizationRepositoryMock;
    @Mock
    private OrganizationMembershipRepository organizationMembershipRepositoryMock;
    @Mock
    private OrganizationAccess organizationAccessMock;
    @Mock
    private OrganizationMapper organizationMapperMock;
    @Mock
    private Organization organizationMock;
    @Mock
    private Organization mappedOrganizationMock;
    @Mock
    private Organization savedOrganizationMock;
    @Mock
    private OrganizationOutput outputMock;

    private OrganizationService organizationService;

    @BeforeEach
    void setUp() {
        organizationService = new OrganizationService(organizationRepositoryMock,
                organizationMembershipRepositoryMock, organizationAccessMock, organizationMapperMock);
    }

    @Test
    void testWhenOrganizationInputValid_thenSaveOrganization() {
        var input = OrganizationTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsBySlug(input.slug())).thenReturn(false);
        when(organizationMapperMock.toOrganization(same(input))).thenReturn(mappedOrganizationMock);
        when(organizationRepositoryMock.save(mappedOrganizationMock)).thenReturn(savedOrganizationMock);
        when(savedOrganizationMock.getId()).thenReturn(TEST_ORGANIZATION_ID);
        when(organizationMapperMock.toOutput(savedOrganizationMock)).thenReturn(outputMock);

        var result = organizationService.createOrganization(input, TEST_USER_ID);

        assertSame(outputMock, result);
        var membershipCaptor = ArgumentCaptor.forClass(OrganizationMembership.class);
        var creationOrder = inOrder(organizationRepositoryMock, organizationMembershipRepositoryMock);
        creationOrder.verify(organizationRepositoryMock).save(mappedOrganizationMock);
        creationOrder.verify(organizationMembershipRepositoryMock).save(membershipCaptor.capture());
        var ownerMembership = membershipCaptor.getValue();
        assertEquals(TEST_ORGANIZATION_ID, ownerMembership.getOrganizationId());
        assertEquals(TEST_USER_ID, ownerMembership.getUserId());
        assertEquals(OrganizationRole.OWNER, ownerMembership.getRole());
    }

    @Test
    void testWhenOrganizationInputNull_thenRejectCreation() {
        assertCreationRejected(null);
    }

    @Test
    void testWhenOrganizationNameBlank_thenRejectCreation() {
        var input = OrganizationTestDataFactory.createInputWithName(BLANK_VALUE);

        assertCreationRejected(input);
    }

    @Test
    void testWhenOrganizationSlugBlank_thenRejectCreation() {
        var input = OrganizationTestDataFactory.createInputWithSlug(BLANK_VALUE);

        assertCreationRejected(input);
    }

    @Test
    void testWhenOrganizationSlugAlreadyExists_thenRejectCreation() {
        var input = OrganizationTestDataFactory.createValidInput();
        when(organizationRepositoryMock.existsBySlug(input.slug())).thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> organizationService.createOrganization(input, TEST_USER_ID)
        );

        verifyNoInteractions(organizationMapperMock);
    }

    @Test
    void testWhenOrganizationExists_thenReturnOrganization() {
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));
        when(organizationMapperMock.toOutput(organizationMock)).thenReturn(outputMock);

        var result = organizationService.getOrganization(TEST_ORGANIZATION_ID);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenOrganizationDoesNotExist_thenRejectRequest() {
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> organizationService.getOrganization(TEST_ORGANIZATION_ID)
        );

        verifyNoInteractions(organizationMapperMock);
    }

    @Test
    void testWhenOrganizationsExist_thenReturnCurrentUsersOrganizations() {
        when(organizationAccessMock.currentUserId()).thenReturn(TEST_USER_ID);
        when(organizationRepositoryMock.findAllByMemberUserId(TEST_USER_ID))
                .thenReturn(List.of(organizationMock));
        when(organizationMapperMock.toOutput(organizationMock)).thenReturn(outputMock);

        var result = organizationService.getOrganizations();

        assertEquals(List.of(outputMock), result);
    }

    @Test
    void testWhenOrganizationUpdateValid_thenSaveUpdatedOrganization() {
        var currentInput = OrganizationTestDataFactory.createValidInput();
        var updatedInput = OrganizationTestDataFactory.createUpdatedInput();
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));
        when(organizationMock.getSlug()).thenReturn(currentInput.slug());
        when(organizationRepositoryMock.existsBySlug(updatedInput.slug())).thenReturn(false);
        when(organizationMapperMock.toUpdatedOrganization(organizationMock, updatedInput))
                .thenReturn(mappedOrganizationMock);
        when(organizationRepositoryMock.save(mappedOrganizationMock)).thenReturn(savedOrganizationMock);
        when(organizationMapperMock.toOutput(savedOrganizationMock)).thenReturn(outputMock);

        var result = organizationService.updateOrganization(TEST_ORGANIZATION_ID, updatedInput);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenUpdatedOrganizationSlugAlreadyExists_thenRejectUpdate() {
        var currentInput = OrganizationTestDataFactory.createValidInput();
        var updatedInput = OrganizationTestDataFactory.createUpdatedInput();
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));
        when(organizationMock.getSlug()).thenReturn(currentInput.slug());
        when(organizationRepositoryMock.existsBySlug(updatedInput.slug())).thenReturn(true);

        assertThrows(
                ResourceAlreadyExistsException.class,
                () -> organizationService.updateOrganization(TEST_ORGANIZATION_ID, updatedInput)
        );

        verifyNoInteractions(organizationMapperMock);
    }

    @Test
    void testWhenOrganizationStatusValid_thenSaveChangedStatus() {
        when(organizationRepositoryMock.findById(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));
        when(organizationMapperMock.withUpdatedStatus(organizationMock, OrganizationStatus.SUSPENDED))
                .thenReturn(mappedOrganizationMock);
        when(organizationRepositoryMock.save(mappedOrganizationMock)).thenReturn(savedOrganizationMock);
        when(organizationMapperMock.toOutput(savedOrganizationMock)).thenReturn(outputMock);

        var result = organizationService.changeOrganizationStatus(TEST_ORGANIZATION_ID, OrganizationStatus.SUSPENDED);

        assertSame(outputMock, result);
    }

    @Test
    void testWhenOrganizationStatusNull_thenRejectStatusChange() {
        assertThrows(
                InvalidRequestException.class,
                () -> organizationService.changeOrganizationStatus(TEST_ORGANIZATION_ID, null)
        );

        verifyNoInteractions(organizationRepositoryMock, organizationMapperMock);
    }

    @Test
    void testWhenOrganizationExists_thenDeleteOrganization() {
        when(organizationRepositoryMock.findByIdForUpdate(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));

        organizationService.deleteOrganization(TEST_ORGANIZATION_ID);

        var deletionOrder = inOrder(organizationRepositoryMock, organizationAccessMock);
        deletionOrder.verify(organizationRepositoryMock).findByIdForUpdate(TEST_ORGANIZATION_ID);
        deletionOrder.verify(organizationAccessMock).requireOwner(TEST_ORGANIZATION_ID);
        deletionOrder.verify(organizationRepositoryMock).deleteById(TEST_ORGANIZATION_ID);
    }

    @Test
    void testWhenCreatorUserIdNull_thenRejectCreation() {
        var input = OrganizationTestDataFactory.createValidInput();

        assertThrows(InvalidRequestException.class, () -> organizationService.createOrganization(input, null));

        verifyNoInteractions(organizationRepositoryMock, organizationMembershipRepositoryMock,
                organizationMapperMock);
    }

    @Test
    void testWhenCallerIsNotOwner_thenRejectDeletion() {
        when(organizationRepositoryMock.findByIdForUpdate(TEST_ORGANIZATION_ID))
                .thenReturn(Optional.of(organizationMock));
        doThrow(ForbiddenException.class).when(organizationAccessMock).requireOwner(TEST_ORGANIZATION_ID);

        assertThrows(ForbiddenException.class, () -> organizationService.deleteOrganization(TEST_ORGANIZATION_ID));

        verify(organizationRepositoryMock, never()).deleteById(TEST_ORGANIZATION_ID);
    }

    private void assertCreationRejected(OrganizationCreateInput input) {
        assertThrows(InvalidRequestException.class, () -> organizationService.createOrganization(input, TEST_USER_ID));
        verifyNoInteractions(organizationRepositoryMock, organizationMapperMock);
    }
}
