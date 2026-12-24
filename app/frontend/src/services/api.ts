import { api } from '@/services/http';
import type { components } from './api-types';
import axios, { type AxiosResponse } from 'axios';

/** Keep the HTTP status when available so callers need not parse messages. */
export type ApiError = Required<components['schemas']['ErrorResponse']> & { status?: number };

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
    const status = error.response?.status
    if (body && typeof body === 'object' && (body.message || body.error)) {
      return { status, error: body.error ?? 'Error', message: body.message ?? body.error ?? 'Unknown error' }
    }
    if (status !== undefined) {
      return { status, error: 'HTTP ' + status, message: `Request failed with status ${status}` }
    }
    return { error: 'Network error', message: 'Could not reach the server' }
  }
  return { error: 'Error', message: error instanceof Error ? error.message : String(error) }
};

/**
 * The data of a successful call, or an `Error` carrying the server's message (spec 0033). For calls a
 * component handles in one `try`/`catch` that shows `errorMessage(e)`.
 */
export const dataOrThrow = <T>(response: ApiResponse<T>): T => {
  ensureOk(response)
  return response.data
}

/** The same check where the code goes on reading `response`: narrows it to the success side, or throws. */
export function ensureOk<T>(response: ApiResponse<T>): asserts response is { success: true; data: T } {
  if (!response.success) throw new Error(response.error.message)
}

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
export type CompetitorUserLinkPreviewResponse = components['schemas']['CompetitorUserLinkPreviewResponse'];
export type PossibleUserResponse = components['schemas']['PossibleUserResponse'];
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

// Spec 0024: score history and the competition lifecycle
export type ScoringHistoryRowResponse = components['schemas']['ScoringHistoryRowResponse'];
export type ScoringHistoryEntryResponse = components['schemas']['ScoringHistoryEntryResponse'];
export type HistorySummaryResponse = components['schemas']['HistorySummaryResponse'];
export type HistoryFilterOptionsResponse = components['schemas']['HistoryFilterOptionsResponse'];
export type HistoryRefResponse = components['schemas']['HistoryRefResponse'];
export type ScoreChangeResponse = components['schemas']['ScoreChangeResponse'];
/** Spec 0035: the check output behind a score. Untrusted: render as plain text only. */
export type ScoreOutputResponse = components['schemas']['ScoreOutputResponse'];
export type DeletedScoresResponse = components['schemas']['DeletedScoresResponse'];
export type DeletedCompetitionResponse = components['schemas']['DeletedCompetitionResponse'];
export type ScoresOutsideTimesResponse = components['schemas']['ScoresOutsideTimesResponse'];
/** The history table's filters; the same filters select what Delete all matching deletes. */
export type HistoryFilter = {
  competitor_id?: number;
  criteria_id?: number;
  from?: string;
  to?: string;
  replaced?: boolean;
  deleted?: boolean;
  batch_id?: string;
};
export type ScoreChangesFilter = { competitor_id?: number; criteria_id?: number; person?: string };

// Spec 0023: scoring agents and checks
export type TargetHostResponse = components['schemas']['TargetHostResponse'];
export type TargetHostRequest = components['schemas']['TargetHostRequest'];
export type CheckScriptResponse = components['schemas']['CheckScriptResponse'];
export type CheckScriptRequest = components['schemas']['CheckScriptRequest'];
export type ScoringCheckResponse = components['schemas']['ScoringCheckResponse'];
export type ScoringCheckRequest = components['schemas']['ScoringCheckRequest'];
export type CompetitorVariablesResponse = components['schemas']['CompetitorVariablesResponse'];
export type CheckRunsResponse = components['schemas']['CheckRunsResponse'];
export type CheckRunEntry = components['schemas']['CheckRunEntry'];
export type RecordedScore = components['schemas']['RecordedScore'];
export type ScoreHoldEntry = components['schemas']['ScoreHoldEntry'];
export type ScoringAgentResponse = components['schemas']['ScoringAgentResponse'];
export type ScoringAgentRequest = components['schemas']['ScoringAgentRequest'];
export type RegisteredAgentResponse = components['schemas']['RegisteredAgentResponse'];
export type NewAgentKeyResponse = components['schemas']['NewAgentKeyResponse'];
export type HeldScoreResponse = components['schemas']['HeldScoreResponse'];
export type ReleasedScoreResponse = components['schemas']['ReleasedScoreResponse'];
// Spec 0042: the Server Built-in Agent
export type BuiltinAgentServerResponse = components['schemas']['BuiltinAgentServerResponse'];
export type BuiltinAgentServerRequest = components['schemas']['BuiltinAgentServerRequest'];
export type BuiltinAgentCompetitionResponse = components['schemas']['BuiltinAgentCompetitionResponse'];
export type BuiltinAgentCompetitionRequest = components['schemas']['BuiltinAgentCompetitionRequest'];
export type BuiltinLoginRequest = components['schemas']['BuiltinLoginRequest'];
export type BuiltinLoginResponse = components['schemas']['BuiltinLoginResponse'];
export type BuiltinSecretInfoResponse = components['schemas']['BuiltinSecretInfoResponse'];
export type BuiltinEffectiveLoginResponse = components['schemas']['BuiltinEffectiveLoginResponse'];
export type BuiltinHostLoginResponse = components['schemas']['BuiltinHostLoginResponse'];
export type BuiltinCompetitionChoiceResponse = components['schemas']['BuiltinCompetitionChoiceResponse'];
export type BuiltinHostKeyResponse = components['schemas']['BuiltinHostKeyResponse'];
export type BuiltinSecretRequest = components['schemas']['BuiltinSecretRequest'];
export type BuiltinSecretKind = 'private_key' | 'password';

export type GeneralMessageResponse = components['schemas']['GeneralMessageResponse'];
export type ErrorResponse = components['schemas']['ErrorResponse']

const buildFormLoginPayload = ({ username, password, rememberMe }: { username: string, password: string, rememberMe: boolean }) => {
  const formData = new URLSearchParams();
  formData.append('username', username);
  formData.append('password', password);
  formData.append('rememberMe', rememberMe ? 'true' : 'false');
  return formData;
};

/** `?a=1&b=x` from the defined values only, appended to the paging parameters. */
const withFilters = (params: PageParams, filters: Record<string, string | number | boolean | undefined>): string => {
  const extra = Object.entries(filters)
    .filter(([, value]) => value !== undefined && value !== null && value !== '')
    .map(([key, value]) => `${key}=${encodeURIComponent(String(value))}`);
  const base = toQueryString(params);
  return extra.length ? (base ? `${base}&` : '?') + extra.join('&') : base;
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
    // Spec 0027: how many recorded scores new times would leave outside, asked before saving them.
    scoresOutside: (id: number, startTime: string, endTime: string): Promise<ApiResponse<ScoresOutsideTimesResponse>> => unwrap(api.get(`/v2/competition/${id}/scores-outside?start_time=${encodeURIComponent(startTime)}&end_time=${encodeURIComponent(endTime)}`)),
    remove: (id: number, competitionName: string): Promise<ApiResponse<GeneralMessageResponse>> =>
      unwrap(api.delete(`/v2/competition/${id}${withFilters({}, { competition_name: competitionName })}`)),
    addCompetitor: (competitionId: number, competitorId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/competition/${competitionId}/competitors/${competitorId}`)),
    removeCompetitor: (competitionId: number, competitorId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/competition/${competitionId}/competitors/${competitorId}`)),
    overwriteCompetitors: (competitionId: number, payload: CompetitionCompetitorsUpdateRequest): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.put(`/v2/competition/${competitionId}/competitors`, payload)),
    archive: (id: number): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.post(`/v2/competition/${id}/archive`)),
    unarchive: (id: number): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.post(`/v2/competition/${id}/unarchive`)),
    deleted: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<DeletedCompetitionResponse>>> => unwrap(api.get(`/v2/competition/deleted${toQueryString(params)}`)),
    restore: (id: number): Promise<ApiResponse<CompetitionResponse>> => unwrap(api.post(`/v2/competition/${id}/restore`)),
  },
  competitors: {
    list: (params: PageParams = {}): Promise<ApiResponse<PagedResponse<CompetitorResponse>>> => unwrap(api.get(`/v2/competitor${toQueryString(params)}`)),
    details: (id: number): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.get(`/v2/competitor/${id}`)),
    byCompetition: (competitionId: number): Promise<ApiResponse<CompetitorResponse[]>> => unwrap(api.get(`/v2/competitor/competition/${competitionId}`)),
    create: (payload: CompetitorUpsertRequest): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.post('/v2/competitor', payload)),
    update: (id: number, payload: CompetitorUpsertRequest): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.put(`/v2/competitor/${id}`, payload)),
    // Spec 0034: the explicit link between a competitor and a user.
    linkedTo: (userId: number): Promise<ApiResponse<PagedResponse<CompetitorResponse>>> =>
      unwrap(api.get(`/v2/competitor?user_id=${userId}&size=100`)),
    linkPreview: (id: number, userId: number): Promise<ApiResponse<CompetitorUserLinkPreviewResponse>> =>
      unwrap(api.get(`/v2/competitor/${id}/user-link-preview?user_id=${userId}`)),
    linkUser: (id: number, userId: number): Promise<ApiResponse<CompetitorResponse>> =>
      unwrap(api.put(`/v2/competitor/${id}/user`, { user_id: userId })),
    unlinkUser: (id: number): Promise<ApiResponse<CompetitorResponse>> => unwrap(api.delete(`/v2/competitor/${id}/user`)),
    possibleUsers: (email?: string, fullName?: string): Promise<ApiResponse<PossibleUserResponse[]>> => {
      const query = new URLSearchParams();
      if (email?.trim()) query.set('email', email.trim());
      if (fullName?.trim()) query.set('full_name', fullName.trim());
      return unwrap(api.get(`/v2/competitor/possible-users?${query.toString()}`));
    },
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
    // Spec 0024: one competition's score history. Every call needs a login session.
    history: {
      list: (competitionId: number, params: PageParams = {}, filter: HistoryFilter = {}): Promise<ApiResponse<PagedResponse<ScoringHistoryRowResponse>>> =>
        unwrap(api.get(`/v2/scoring/history/competition/${competitionId}${withFilters(params, filter)}`)),
      filters: (competitionId: number): Promise<ApiResponse<HistoryFilterOptionsResponse>> =>
        unwrap(api.get(`/v2/scoring/history/competition/${competitionId}/filters`)),
      // Spec 0035: every change takes an optional reason (up to 500 characters).
      add: (competitionId: number, payload: { competitor_id: number; criteria_id: number; points: number; reason?: string }): Promise<ApiResponse<ScoringHistoryEntryResponse>> =>
        unwrap(api.post(`/v2/scoring/history/competition/${competitionId}`, payload)),
      correct: (competitionId: number, scoreId: number, points: number, reason?: string): Promise<ApiResponse<ScoringHistoryEntryResponse>> =>
        unwrap(api.post(`/v2/scoring/history/competition/${competitionId}/${scoreId}/corrections`, { points, reason })),
      deleteOne: (competitionId: number, scoreId: number, reason?: string): Promise<ApiResponse<DeletedScoresResponse>> =>
        unwrap(api.delete(`/v2/scoring/history/competition/${competitionId}/${scoreId}${withFilters({}, { reason })}`)),
      summary: (competitionId: number, filter: HistoryFilter = {}): Promise<ApiResponse<HistorySummaryResponse>> =>
        unwrap(api.get(`/v2/scoring/history/competition/${competitionId}/summary${withFilters({}, filter)}`)),
      deleteMatching: (competitionId: number, filter: HistoryFilter, expectedCount: number, competitionName: string, reason?: string): Promise<ApiResponse<DeletedScoresResponse>> =>
        unwrap(api.delete(`/v2/scoring/history/competition/${competitionId}${withFilters({}, { ...filter, expected_count: expectedCount, competition_name: competitionName, reason })}`)),
      restore: (competitionId: number, ids: number[], reason?: string): Promise<ApiResponse<ScoringHistoryEntryResponse[]>> =>
        unwrap(api.post(`/v2/scoring/history/competition/${competitionId}/restore`, { ids, reason })),
      /** Needs VIEW_SCORING_HISTORY and VIEW_SCORING_CHECKS in the competition. */
      output: (competitionId: number, scoreId: number): Promise<ApiResponse<ScoreOutputResponse>> =>
        unwrap(api.get(`/v2/scoring/history/competition/${competitionId}/${scoreId}/output`)),
      changes: (competitionId: number, params: PageParams = {}, filter: ScoreChangesFilter = {}): Promise<ApiResponse<PagedResponse<ScoreChangeResponse>>> =>
        unwrap(api.get(`/v2/scoring/history/competition/${competitionId}/changes${withFilters(params, filter)}`)),
    },
    // Spec 0023: a competition's checks, agents and their runs.
    checks: {
      runs: (competitionId: number): Promise<ApiResponse<CheckRunsResponse>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/check-runs`)),
      hosts: (competitionId: number): Promise<ApiResponse<TargetHostResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/target-hosts`)),
      createHost: (competitionId: number, payload: TargetHostRequest): Promise<ApiResponse<TargetHostResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/target-hosts`, payload)),
      updateHost: (competitionId: number, id: number, payload: TargetHostRequest): Promise<ApiResponse<TargetHostResponse>> => unwrap(api.put(`/v2/scoring/competition/${competitionId}/target-hosts/${id}`, payload)),
      removeHost: (competitionId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/competition/${competitionId}/target-hosts/${id}`)),
      scripts: (competitionId: number): Promise<ApiResponse<CheckScriptResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/scripts`)),
      createScript: (competitionId: number, payload: CheckScriptRequest): Promise<ApiResponse<CheckScriptResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/scripts`, payload)),
      updateScript: (competitionId: number, id: number, payload: CheckScriptRequest): Promise<ApiResponse<CheckScriptResponse>> => unwrap(api.put(`/v2/scoring/competition/${competitionId}/scripts/${id}`, payload)),
      removeScript: (competitionId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/competition/${competitionId}/scripts/${id}`)),
      list: (competitionId: number): Promise<ApiResponse<ScoringCheckResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/checks`)),
      create: (competitionId: number, payload: ScoringCheckRequest): Promise<ApiResponse<ScoringCheckResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/checks`, payload)),
      update: (competitionId: number, id: number, payload: ScoringCheckRequest): Promise<ApiResponse<ScoringCheckResponse>> => unwrap(api.put(`/v2/scoring/competition/${competitionId}/checks/${id}`, payload)),
      remove: (competitionId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/competition/${competitionId}/checks/${id}`)),
      variables: (competitionId: number): Promise<ApiResponse<CompetitorVariablesResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/competitor-variables`)),
      setVariables: (competitionId: number, competitorId: number, variables: Record<string, string | number>): Promise<ApiResponse<CompetitorVariablesResponse>> =>
        unwrap(api.put(`/v2/scoring/competition/${competitionId}/competitor-variables/${competitorId}`, { variables })),
      /** {@code runId}: the run on screen, whose output the score keeps (409 if a newer run replaced it). */
      setPoints: (competitionId: number, competitorId: number, criterionId: number, points: number, runId?: string, reason?: string): Promise<ApiResponse<HeldScoreResponse>> =>
        unwrap(api.put(`/v2/scoring/competition/${competitionId}/competitor/${competitorId}/criteria/${criterionId}/hold`, { points, run_id: runId, reason })),
      release: (competitionId: number, competitorId: number, criterionId: number): Promise<ApiResponse<ReleasedScoreResponse>> =>
        unwrap(api.delete(`/v2/scoring/competition/${competitionId}/competitor/${competitorId}/criteria/${criterionId}/hold`)),
    },
    agents: {
      list: (competitionId: number): Promise<ApiResponse<ScoringAgentResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/agents`)),
      register: (competitionId: number, payload: ScoringAgentRequest): Promise<ApiResponse<RegisteredAgentResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/agents`, payload)),
      update: (competitionId: number, id: number, payload: ScoringAgentRequest): Promise<ApiResponse<ScoringAgentResponse>> => unwrap(api.put(`/v2/scoring/competition/${competitionId}/agents/${id}`, payload)),
      /** Makes the agent the competition's default agent (spec 0030). */
      makeDefault: (competitionId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.put(`/v2/scoring/competition/${competitionId}/agents/${id}/default`)),
      renewKey: (competitionId: number, id: number): Promise<ApiResponse<NewAgentKeyResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/agents/${id}/key`)),
      remove: (competitionId: number, id: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.delete(`/v2/scoring/competition/${competitionId}/agents/${id}`)),
      /** The competitor's own agent for checks that name no agent; null returns them to the default agent. */
      setCompetitorAgent: (competitionId: number, competitorId: number, agentId: number | null): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.put(`/v2/scoring/competition/${competitionId}/competitor-agents/${competitorId}`, { agent_id: agentId })),
      closeScoring: (competitionId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/agent-scoring/close`)),
      reopenScoring: (competitionId: number): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.post(`/v2/scoring/competition/${competitionId}/agent-scoring/reopen`)),
    },
    // Spec 0042: the Server Built-in Agent. Every call answers 404 while BUILTIN_AGENT_ENABLED is off. Secrets are write-only.
    builtinAgent: {
      server: (): Promise<ApiResponse<BuiltinAgentServerResponse>> => unwrap(api.get('/v2/scoring/builtin-agent')),
      updateServer: (payload: BuiltinAgentServerRequest): Promise<ApiResponse<BuiltinAgentServerResponse>> => unwrap(api.put('/v2/scoring/builtin-agent', payload)),
      setServerSecret: (payload: BuiltinSecretRequest): Promise<ApiResponse<GeneralMessageResponse>> => unwrap(api.put('/v2/scoring/builtin-agent/secret', payload)),
      removeServerSecret: (jump: boolean, kind: BuiltinSecretKind): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.delete('/v2/scoring/builtin-agent/secret', { params: { jump, kind } })),
      setUseServerLogins: (competitionId: number, useServerLogins: boolean): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.put(`/v2/scoring/builtin-agent/competitions/${competitionId}`, { use_server_logins: useServerLogins })),
      logins: (competitionId: number): Promise<ApiResponse<BuiltinAgentCompetitionResponse>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/builtin-agent/logins`)),
      updateLogins: (competitionId: number, payload: BuiltinAgentCompetitionRequest): Promise<ApiResponse<BuiltinAgentCompetitionResponse>> =>
        unwrap(api.put(`/v2/scoring/competition/${competitionId}/builtin-agent/logins`, payload)),
      setSecret: (competitionId: number, payload: BuiltinSecretRequest): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.put(`/v2/scoring/competition/${competitionId}/builtin-agent/secret`, payload)),
      removeSecret: (competitionId: number, hostId: number | null, jump: boolean, kind: BuiltinSecretKind): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.delete(`/v2/scoring/competition/${competitionId}/builtin-agent/secret`, { params: { host_id: hostId ?? undefined, jump, kind } })),
      hostKeys: (competitionId: number): Promise<ApiResponse<BuiltinHostKeyResponse[]>> => unwrap(api.get(`/v2/scoring/competition/${competitionId}/builtin-agent/host-keys`)),
      addHostKey: (competitionId: number, hostName: string, key: string): Promise<ApiResponse<BuiltinHostKeyResponse>> =>
        unwrap(api.post(`/v2/scoring/competition/${competitionId}/builtin-agent/host-keys`, { host_name: hostName, key })),
      removeHostKey: (competitionId: number, hostName: string, fingerprint: string): Promise<ApiResponse<GeneralMessageResponse>> =>
        unwrap(api.delete(`/v2/scoring/competition/${competitionId}/builtin-agent/host-keys`, { params: { host_name: hostName, fingerprint } })),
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
