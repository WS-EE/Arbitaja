import { api } from '@/services/http';
import type { components } from './api-types';
import axios, { type AxiosResponse } from 'axios';

/** Error side of `ApiResponse`; `unwrap` always fills in both fields. */
export type ApiError = Required<components['schemas']['ErrorResponse']>;

export type ApiResponse<T> =
  | { success: true; data: T }
  | { success: false; error: ApiError };

export type PagedResponse<T> = {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type PageParams = {
  search?: string;
  page?: number;
  size?: number;
  sort?: string;
  status?: string;
};

/**
 * Turns any failure into an `ErrorResponse`, so callers can always read `error.message`:
 * the backend's JSON error body when there is one, otherwise a generic message (network
 * errors, timeouts, or a non-JSON body such as nginx's 502 page while the backend restarts).
 */
const toErrorResponse = (error: unknown): ApiError => {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as Partial<ErrorResponse> | undefined
    if (body && typeof body === 'object' && (body.message || body.error)) {
      return { error: body.error ?? 'Error', message: body.message ?? body.error ?? 'Unknown error' }
    }
    if (error.response) {
      return { error: 'HTTP ' + error.response.status, message: `Request failed with status ${error.response.status}` }
    }
    return { error: 'Network error', message: 'Could not reach the server' }
  }
  return { error: 'Error', message: error instanceof Error ? error.message : String(error) }
};

const unwrap = <T>(promise: Promise<AxiosResponse<T>>): Promise<ApiResponse<T>> =>
  promise.then(response => ({ success: true, data: response.data } as const))
         .catch(error => ({ success: false, error: toErrorResponse(error) } as const));

export type UserProfileResponse = components['schemas']['UserProfileResponse'];
export type UpdateUserRequest = components['schemas']['UpdateUserRequest'];
export type ChangePasswordRequest = components['schemas']['ChangePasswordRequest'];

export type SignupRequest = components['schemas']['SignupRequest'];
export type SignupResponse = components['schemas']['SignupResponse'];

export type ApproveSignupRequest = components['schemas']["ApproveSignupRequest"]

export type SchoolResponse = components['schemas']['SchoolResponse'];
export type SchoolUpsertRequest = components['schemas']['SchoolUpsertRequest'];

export type CompetitionResponse = components['schemas']['CompetitionResponse'];
export type CompetitionUpsertRequest = components['schemas']['CompetitionUpsertRequest'];
export type CompetitionCompetitorsUpdateRequest = components['schemas']['OverwriteCompetitionCompetitorsRequest'];

export type CompetitorResponse = components['schemas']['CompetitorResponse'];
export type CompetitorUpsertRequest = components['schemas']['CompetitorUpsertRequest'];
export type PersonalDataResponse = components['schemas']['PersonalDataResponse'];

export type ScoringDashboardResponse = components['schemas']['ScoringDashboardResponse'];
export type CompetitorDashboardResponse = components['schemas']['CompetitorDashboardResponse'];
export type CompetitionScoringCriteriaResultsResponse = components['schemas']['CompetitionScoringCriteriaResultsResponse'];
export type CompetitorCriteriaResultsResponse = components['schemas']['CompetitorCriteriaResultsResponse'];
export type CriterionResultResponse = components['schemas']['CriterionResultResponse'];
export type ScoringCriterionResponse = components['schemas']['ScoringCriterionResponse'];
export type ScoringCriterionUpsertRequest = components['schemas']['ScoringCriterionUpsertRequest'];

export type RoleRequest = components['schemas']['CreateRoleRequest'];
export type CreateRoleRequest = components['schemas']['CreateRoleRequest'];
export type RoleResponse = components['schemas']['RoleResponse'];
export type RoleHierarchyResponse = components['schemas']['RoleHierarchyResponse'];
export type RoleRefResponse = components['schemas']['RoleRefResponse'];
export type OverWriteRolePermissionsRequest = components["schemas"]["AddPermissionToRoleRequest"]

export type PermissionResponse = components['schemas']["PermissionResponse"]
export type RoleAssignmentResponse = components['schemas']['RoleAssignmentResponse'];
export type RoleAssignmentRequest = components['schemas']['RoleAssignmentRequest'];
export type SessionResponse = components['schemas']['SessionResponse'];
export type SodConstraintResponse = components['schemas']['SodConstraintResponse'];
export type SodConstraintRequest = components['schemas']['SodConstraintRequest'];
export type AuditEventResponse = components['schemas']['AuditEventResponse'];
export type AuditEventFilter = {
  action?: AuditEventResponse['action'];
  actor_user_id?: number;
  target_user_id?: number;
  role_id?: number;
};

export type ApiKeyResponse = components['schemas']['ApiKeyResponse'];
export type CreatedApiKeyResponse = components['schemas']['CreatedApiKeyResponse'];
export type CreateApiKeyRequest = components['schemas']['CreateApiKeyRequest'];
export type ApiKeySettingsResponse = components['schemas']['ApiKeySettingsResponse'];
export type ApiKeyFilter = {
  owner_user_id?: number;
  competition_id?: number;
  state?: ApiKeyResponse['state'];
};

export type GeneralMessageResponse = components['schemas']['GeneralMessageResponse'];
export type ErrorResponse = components['schemas']['ErrorResponse']

const buildFormLoginPayload = ({ username, password, rememberMe }: { username: string, password: string, rememberMe: boolean }) => {
  const formData = new URLSearchParams();
  formData.append('username', username);
  formData.append('password', password);
  formData.append('rememberMe', rememberMe ? 'true' : 'false');
  return formData;
};

const toQueryString = (params: PageParams): string => {
  const parts: string[] = [];
  if (params.search) parts.push(`search=${encodeURIComponent(params.search)}`);
  if (params.page !== undefined) parts.push(`page=${params.page}`);
  if (params.size !== undefined) parts.push(`size=${params.size}`);
  if (params.sort) parts.push(`sort=${encodeURIComponent(params.sort)}`);
  if (params.status) parts.push(`status=${encodeURIComponent(params.status)}`);
  return parts.length ? `?${parts.join('&')}` : '';
};

export const apiClient = {
  health: (): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.get('/health')),
  auth: {
    currentUser: (): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.get('/v2/user/auth')),
    session: (): Promise<ApiResponse<SessionResponse>> => unwrap(api.get('/v2/user/me/session')),
    setActiveRoles: (roleIds: number[]): Promise<ApiResponse<SessionResponse>> =>
      unwrap(api.put('/v2/user/me/session/active-roles', { role_ids: roleIds })),
    login: ({ username, password, rememberMe }: { username: string, password: string, rememberMe: boolean }): Promise<ApiResponse<UserProfileResponse>> => {
      const formData = buildFormLoginPayload({ username, password, rememberMe });
      return unwrap(api.post('/login-user', formData, {
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      }));
    },
    logout: (): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post('/logout')),
  },
  users: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<UserProfileResponse>>> => unwrap(api.get(`/v2/user${toQueryString(params)}`)),
    details: (id: number): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.get(`/v2/user/${id}`)),
    update: (id: number, payload: UpdateUserRequest): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.put(`/v2/user/${id}`, payload)),
    delete: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/user/${id}`)),
    changePassword: (id: number, payload: ChangePasswordRequest): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.put(`/v2/user/change-password/${id}`, payload)),
    roles: (id: number): Promise<ApiResponse<RoleAssignmentResponse[]>> => unwrap(api.get(`/v2/user/${id}/roles`)),
    permissions: (id: number, competitionId?: number): Promise<ApiResponse<PermissionResponse[]>> =>
      unwrap(api.get(`/v2/user/${id}/permissions${competitionId !== undefined ? `?competition_id=${competitionId}` : ''}`)),
    overwriteUserRoles: (id: number, assignments: RoleAssignmentRequest[]): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.put(`/v2/user/${id}/roles`, { assignments })),
    addRoleAssignment: (id: number, assignment: RoleAssignmentRequest): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.post(`/v2/user/${id}/roles`, assignment)),
    adminCreate: (payload: SignupRequest): Promise<ApiResponse<UserProfileResponse>> => unwrap(api.post('/v2/user/admin-create', payload)),
    signup: (payload: SignupRequest): Promise<ApiResponse<SignupResponse>> => unwrap(api.post('/v2/signup', payload)),
    signupList: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<SignupResponse>>> => unwrap(api.get(`/v2/signup/signup${toQueryString(params)}`)),
    approveSignup: (id: number, payload: ApproveSignupRequest): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/signup/signup/${id}/approve`, payload)),
    declineSignup: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/signup/signup/${id}`)),
  },
  schools: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<SchoolResponse>>> => unwrap(api.get(`/v2/schools${toQueryString(params)}`)),
    create: (payload: SchoolUpsertRequest): Promise<ApiResponse<SchoolResponse>> => unwrap(api.post('/v2/schools', payload)),
    update: (id: number, payload: SchoolUpsertRequest): Promise<ApiResponse<SchoolResponse>> => unwrap(api.put(`/v2/schools/${id}`, payload)),
    remove: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/schools/${id}`)),
  },
  competitions: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<CompetitionResponse>>> => unwrap(api.get(`/v2/competition${toQueryString(params)}`)),
    details: (id: number): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.get(`/v2/competition/${id}`)),
    create: (payload: CompetitionUpsertRequest): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.post('/v2/competition', payload)),
    update: (id: number, payload: CompetitionUpsertRequest): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.put(`/v2/competition/${id}`, payload)),
    remove: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/competition/${id}`)),
    addCompetitor: (competitionId: number, competitorId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/competition/${competitionId}/competitors/${competitorId}`)),
    removeCompetitor: (competitionId: number, competitorId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/competition/${competitionId}/competitors/${competitorId}`)),
    overwriteCompetitors: (competitionId: number, payload: CompetitionCompetitorsUpdateRequest): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.put(`/v2/competition/${competitionId}/competitors`, payload)),
  },
  competitors: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<CompetitorResponse>>> => unwrap(api.get(`/v2/competitor${toQueryString(params)}`)),
    details: (id: number): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.get(`/v2/competitor/${id}`)),
    byCompetition: (competitionId: number): Promise<ApiResponse<CompetitorResponse[]>> => unwrap(api.get(`/v2/competitor/competition/${competitionId}`)),
    create: (payload: CompetitorUpsertRequest): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.post('/v2/competitor', payload)),
    update: (id: number, payload: CompetitorUpsertRequest): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.put(`/v2/competitor/${id}`, payload)),
  },
  scoring: {
    dashboard: {
      history: (competitionId: number): Promise<ApiResponse<ScoringDashboardResponse>> => unwrap(api.get(`/v2/scoring/dashboard/competition/${competitionId}/history`)),
      criteria: (competitionId: number): Promise<ApiResponse<CompetitionScoringCriteriaResultsResponse>> => unwrap(api.get(`/v2/scoring/dashboard/competition/${competitionId}/criteria`)),
      criteriaForCompetitor: (competitionId: number, competitorId: number): Promise<ApiResponse<CompetitorCriteriaResultsResponse>> =>
        unwrap(api.get(`/v2/scoring/dashboard/competition/${competitionId}/criteria/competitor/${competitorId}`)),
    },
    criteria: {
      list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<ScoringCriterionResponse>>> => unwrap(api.get(`/v2/scoring/criteria${toQueryString(params)}`)),
      byId: (id: number): Promise<ApiResponse<ScoringCriterionResponse>> => unwrap(api.get(`/v2/scoring/criteria/${id}`)),
      byCompetition: (competitionId: number): Promise<ApiResponse<ScoringCriterionResponse[]>> => unwrap(api.get(`/v2/scoring/criteria/by-competition/${competitionId}`)),
      create: (payload: ScoringCriterionUpsertRequest): Promise<ApiResponse<ScoringCriterionResponse>> => unwrap(api.post('/v2/scoring/criteria', payload)),
      update: (id: number, payload: ScoringCriterionUpsertRequest): Promise<ApiResponse<ScoringCriterionResponse>> => unwrap(api.put(`/v2/scoring/criteria/${id}`, payload)),
      remove: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/criteria/${id}`)),
      linkToCompetition: (criterionId: number, competitionId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/scoring/criteria/${criterionId}/competitions/${competitionId}`)),
      removeFromCompetition: (criterionId: number, competitionId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/criteria/${criterionId}/competitions/${competitionId}`)),
    },
  },
  sodConstraints: {
    list: (): Promise<ApiResponse<SodConstraintResponse[]>> => unwrap(api.get('/v2/sod-constraints')),
    create: (payload: SodConstraintRequest): Promise<ApiResponse<SodConstraintResponse>> => unwrap(api.post('/v2/sod-constraints', payload)),
    update: (id: number, payload: SodConstraintRequest): Promise<ApiResponse<SodConstraintResponse>> => unwrap(api.put(`/v2/sod-constraints/${id}`, payload)),
    delete: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/sod-constraints/${id}`)),
  },
  roles: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<RoleResponse>>> => unwrap(api.get(`/v2/roles${toQueryString(params)}`)),
    byId: (id: number): Promise<ApiResponse<RoleResponse>> => unwrap(api.get(`/v2/roles/${id}`)),
    create: (payload: RoleRequest): Promise<ApiResponse<RoleResponse>> => unwrap(api.post('/v2/roles/create', payload)),
    update: (id: number, payload: RoleRequest): Promise<ApiResponse<RoleResponse>> => unwrap(api.put(`/v2/roles/${id}`, payload)),
    delete: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/roles/${id}`)),
    overwriteRolePermissions: (roleId: number, payload: OverWriteRolePermissionsRequest): Promise<ApiResponse<RoleResponse>> => unwrap(api.put(`/v2/roles/${roleId}/permissions`, payload)),
    users: (id: number, inherited = false): Promise<ApiResponse<RoleAssignmentResponse[]>> =>
      unwrap(api.get(`/v2/roles/${id}/users${inherited ? '?inherited=true' : ''}`)),
    permissions: (id: number, inherited = false): Promise<ApiResponse<PermissionResponse[]>> =>
      unwrap(api.get(`/v2/roles/${id}/permissions${inherited ? '?inherited=true' : ''}`)),
    hierarchy: (id: number): Promise<ApiResponse<RoleHierarchyResponse>> => unwrap(api.get(`/v2/roles/${id}/hierarchy`)),
    setJuniors: (id: number, juniorRoleIds: number[]): Promise<ApiResponse<RoleHierarchyResponse>> =>
      unwrap(api.put(`/v2/roles/${id}/juniors`, { junior_role_ids: juniorRoleIds })),
  },
  audit: {
    list: (params: PageParams & AuditEventFilter = {}): Promise<ApiResponse<PagedResponse<AuditEventResponse>>> => {
      const filters = (['action', 'actor_user_id', 'target_user_id', 'role_id'] as const)
        .filter((key) => params[key] !== undefined && params[key] !== null)
        .map((key) => `${key}=${encodeURIComponent(String(params[key]))}`);
      const base = toQueryString(params);
      const query = filters.length ? (base ? `${base}&` : '?') + filters.join('&') : base;
      return unwrap(api.get(`/v2/audit-events${query}`));
    },
  },
  apiKeys: {
    settings: (): Promise<ApiResponse<ApiKeySettingsResponse>> => unwrap(api.get('/v2/api-keys/settings')),
    listOwn: (): Promise<ApiResponse<ApiKeyResponse[]>> => unwrap(api.get('/v2/user/me/api-keys')),
    createOwn: (payload: CreateApiKeyRequest): Promise<ApiResponse<CreatedApiKeyResponse>> => unwrap(api.post('/v2/user/me/api-keys', payload)),
    revokeOwn: (id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/user/me/api-keys/${id}`)),
    listForUser: (userId: number): Promise<ApiResponse<ApiKeyResponse[]>> => unwrap(api.get(`/v2/user/${userId}/api-keys`)),
    createForUser: (userId: number, payload: CreateApiKeyRequest): Promise<ApiResponse<CreatedApiKeyResponse>> => unwrap(api.post(`/v2/user/${userId}/api-keys`, payload)),
    revokeForUser: (userId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/user/${userId}/api-keys/${id}`)),
    list: (params: PageParams & ApiKeyFilter = {}): Promise<ApiResponse<PagedResponse<ApiKeyResponse>>> => {
      const filters = (['owner_user_id', 'competition_id', 'state'] as const)
        .filter((key) => params[key] !== undefined && params[key] !== null)
        .map((key) => `${key}=${encodeURIComponent(String(params[key]))}`);
      const base = toQueryString(params);
      const query = filters.length ? (base ? `${base}&` : '?') + filters.join('&') : base;
      return unwrap(api.get(`/v2/api-keys${query}`));
    },
  },
  permissions: {
    list: (): Promise<ApiResponse<PermissionResponse[]>> => unwrap(api.get('/v2/permissions')),
  }
};
