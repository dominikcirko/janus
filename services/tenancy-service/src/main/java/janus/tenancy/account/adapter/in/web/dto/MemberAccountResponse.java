package janus.tenancy.account.adapter.in.web.dto;

import java.util.UUID;

public record MemberAccountResponse(UUID userId, String displayName, String email, String pictureUri) {
}
