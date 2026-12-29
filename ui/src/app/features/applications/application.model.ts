export type ClientAuthenticationMethod = 'none' | 'client_secret_basic';

export type ClientGrantType =
  | 'authorization_code'
  | 'refresh_token'
  | 'client_credentials'
  | 'urn:ietf:params:oauth:grant-type:device_code';

export interface ClientMetadata {
  readonly client_id: string;
  readonly client_type: 'PUBLIC' | 'CONFIDENTIAL';
  readonly client_status: 'ACTIVE' | 'DISABLED';
  readonly redirect_uris: readonly string[];
  readonly token_endpoint_auth_method: ClientAuthenticationMethod;
  readonly grant_types: readonly ClientGrantType[];
  readonly response_types: readonly 'code'[];
  readonly client_name?: string;
  readonly client_uri?: string;
  readonly scope?: string;
  readonly description?: string;
}

export interface ClientUpdateRequest {
  readonly redirect_uris: readonly string[];
  readonly client_name: string | null;
  readonly client_uri: string | null;
  readonly scope: string | null;
  readonly description: string | null;
}

export interface ClientRegistrationRequest extends ClientUpdateRequest {
  readonly token_endpoint_auth_method: ClientAuthenticationMethod | null;
  readonly grant_types: readonly ClientGrantType[] | null;
  readonly response_types: readonly 'code'[] | null;
}

export interface ClientRegistrationResponse
  extends Omit<ClientMetadata, 'client_type' | 'client_status'> {
  readonly client_secret?: string;
  readonly client_id_issued_at: number;
  readonly client_secret_expires_at?: number;
}
