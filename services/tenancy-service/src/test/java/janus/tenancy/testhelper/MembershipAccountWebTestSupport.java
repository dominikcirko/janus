package janus.tenancy.testhelper;

import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.organization.adapter.in.web.OrganizationMembershipController;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.model.Organization;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.tenant.adapter.in.web.TenantMembershipController;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.tenant.application.port.usecase.model.Tenant;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.Optional;

import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.CALLER_MEMBERSHIP_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.ORGANIZATION_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.TENANT_ID;
import static janus.tenancy.testdata.MembershipAccountTestData.organizationMembership;
import static janus.tenancy.testdata.MembershipAccountTestData.tenantMembership;
import static org.mockito.Mockito.when;

@WebMvcTest({OrganizationMembershipController.class, TenantMembershipController.class})
@Import(MembershipAccountWebTestConfig.class)
public abstract class MembershipAccountWebTestSupport {

    private static final String SCOPE_PREFIX = "SCOPE_";

    @Autowired
    protected MockMvc mockMvc;

    @MockitoBean
    protected OrganizationRepository organizations;
    @MockitoBean
    protected OrganizationMembershipRepository organizationMembers;
    @MockitoBean
    protected OrganizationCreationPermissionRepository creationPermissions;
    @MockitoBean
    protected TenantRepository tenants;
    @MockitoBean
    protected TenantMembershipRepository tenantMembers;
    @MockitoBean
    protected MemberAccountDirectory accounts;

    @BeforeEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void releaseAuthentication() {
        SecurityContextHolder.clearContext();
    }

    protected void authenticate(JanusApiScope... scopes) {
        var authorities = Arrays.stream(scopes).map(scope -> new SimpleGrantedAuthority(SCOPE_PREFIX + scope.value())).toList();
        SecurityContextHolder.getContext().setAuthentication(new PreAuthenticatedAuthenticationToken(CALLER_ID, null, authorities));
    }

    protected void organizationCaller(OrganizationRole role) {
        when(organizationMembers.findByOrganizationIdAndUserId(ORGANIZATION_ID, CALLER_ID))
                .thenReturn(Optional.of(organizationMembership(CALLER_MEMBERSHIP_ID, ORGANIZATION_ID, CALLER_ID, role)));
    }

    protected void tenantCaller(TenantRole role, TenantMembershipStatus status) {
        when(tenantMembers.findByTenantIdAndUserId(TENANT_ID, CALLER_ID))
                .thenReturn(Optional.of(tenantMembership(CALLER_MEMBERSHIP_ID, TENANT_ID, CALLER_ID, role, status)));
    }

    protected void lockOrganization() {
        when(organizations.findByIdForUpdate(ORGANIZATION_ID)).thenReturn(Optional.of(Organization.builder().id(ORGANIZATION_ID).build()));
    }

    protected void lockTenant() {
        when(tenants.findByIdForUpdate(TENANT_ID)).thenReturn(Optional.of(Tenant.builder().id(TENANT_ID).build()));
    }

    protected void storedOrganizationMembership(OrganizationMembership membership) {
        when(organizationMembers.findById(membership.getId())).thenReturn(Optional.of(membership));
        when(organizationMembers.findOrganizationIdById(membership.getId())).thenReturn(Optional.of(membership.getOrganizationId()));
    }

    protected void storedTenantMembership(TenantMembership membership) {
        when(tenantMembers.findById(membership.getId())).thenReturn(Optional.of(membership));
        when(tenantMembers.findTenantIdById(membership.getId())).thenReturn(Optional.of(membership.getTenantId()));
    }
}
