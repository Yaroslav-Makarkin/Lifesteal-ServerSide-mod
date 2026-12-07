/**
 * Task submission payload from ChatGPT
 */
export interface TaskPayload {
    objective: string;
    requirements: string[];
    risk: 'LOW' | 'MEDIUM' | 'HIGH';
    context?: {
        gitStatus?: 'clean' | 'dirty';
        currentBranch?: string;
        relevantFiles?: string[];
    };
    constraints?: string[];
    approvalRequired?: string[];
}
/**
 * Task submission format (ChatGPT → OpenCode)
 */
export interface TaskSubmission {
    schemaVersion: 1;
    bridgeId: string;
    taskId: string;
    submittedAt: string;
    source: 'chatgpt';
    payload: TaskPayload & {
        context: {
            gitStatus: 'clean' | 'dirty';
            currentBranch: string;
            relevantFiles: string[];
        };
        constraints: string[];
        approvalRequired: string[];
    };
    metadata: {
        chatgptSessionId?: string;
        priority: 'low' | 'normal' | 'high';
        timeoutMinutes: number;
    };
}
/**
 * Execution result format (OpenCode → ChatGPT)
 */
export interface ExecutionResult {
    schemaVersion: 1;
    bridgeId: string;
    taskId: string;
    completedAt: string;
    source: 'opencode';
    status: 'COMPLETED' | 'FAILED' | 'BLOCKED' | 'APPROVAL_REQUIRED';
    result: {
        verdict: 'PASS' | 'PARTIAL' | 'FAIL' | 'BLOCKED';
        phasesCompleted: number;
        phasesTotal: number;
        evidence: string[];
        changedFiles: string[];
        approvals: Array<{
            action: string;
            category: string;
            status: 'pending' | 'granted' | 'denied' | 'cancelled' | 'expired';
            decidedAt: string;
        }>;
        blockers: string[];
    };
    taskStateRef: string;
}
/**
 * Real-time status update
 */
export interface StatusUpdate {
    schemaVersion: 1;
    bridgeId: string;
    taskId: string;
    updatedAt: string;
    phase: number;
    phaseName: string;
    phaseStatus: 'PENDING' | 'IN_PROGRESS' | 'VERIFIED' | 'BLOCKED';
    currentAction: string;
    subagentSessionId: string;
    pendingApprovals: Array<{
        action: string;
        category: string;
    }>;
    lastCheckpoint: string;
}
/**
 * Approval record
 */
export interface ApprovalRecord {
    id: string;
    action: string;
    category: string;
    reason: string;
    details: string;
    scope: Record<string, unknown>;
    status: 'pending' | 'granted' | 'denied' | 'cancelled' | 'expired';
    requestedAt: string;
    decidedAt?: string;
    decidedBy: 'user';
    taskId: string;
    phaseId: string;
    requestedBy: 'primary-agent' | 'subagent';
    emergency: boolean;
    singleUse?: boolean;
    usedAt?: string;
    expiredAt?: string;
    expiredReason?: string;
}
/**
 * Task state (persisted)
 */
export interface TaskState {
    schemaVersion: 1;
    taskId: string;
    objective: string;
    phase: number;
    totalPhases: number;
    taskSpec: {
        primaryType: string;
        secondaryTypes: string[];
        requirementIds: string[];
        risk: 'LOW' | 'MEDIUM' | 'HIGH';
    };
    phasePlan: {
        phases: Array<{
            id: string;
            name: string;
            scope: string[];
            requirements: string[];
            acceptance: string;
            verification: string;
            dependencies: string[];
        }>;
        acceptanceCriteria: string[];
        verificationPlan: {
            compile: string;
            tests: string;
            verify: string;
            manual: string[];
        };
        risks: string[];
        approvalGates: string[];
    };
    phases: Array<{
        id: string;
        name: string;
        status: 'PENDING' | 'IN_PROGRESS' | 'VERIFIED' | 'BLOCKED';
        scope: string[];
        requirements: string[];
        acceptance: string;
        evidence: string[];
        subagentSessionId?: string;
        commandsRun: string[];
        startedAt?: string;
        completedAt?: string;
        verificationResult?: {
            verdict: 'PASS' | 'PARTIAL' | 'FAIL' | 'BLOCKED';
            details: string;
        };
    }>;
    blockers: Array<{
        phase: string;
        reason: string;
        details: string;
    }>;
    approvals: ApprovalRecord[];
    repairAttempts: Record<string, number>;
    createdAt: string;
    updatedAt: string;
    lastCheckpoint: string;
    checkpointReason: string;
}
/**
 * Bridge directory paths
 */
export interface BridgePaths {
    BRIDGE_DIR: string;
    INBOX_DIR: string;
    OUTBOX_DIR: string;
    STATUS_DIR: string;
    ARCHIVE_DIR: string;
    LOCK_DIR: string;
}
/**
 * MCP Tool input types
 */
export interface SubmitTaskInput {
    objective: string;
    requirements: string[];
    risk: 'LOW' | 'MEDIUM' | 'HIGH';
    context?: {
        gitStatus?: 'clean' | 'dirty';
        currentBranch?: string;
        relevantFiles?: string[];
    };
    constraints?: string[];
    approvalRequired?: string[];
    chatgptSessionId?: string;
    priority?: 'low' | 'normal' | 'high';
    timeoutMinutes?: number;
}
export interface GetTaskStatusInput {
    taskId: string;
}
export interface GetTaskResultInput {
    taskId: string;
}
export interface ApproveActionInput {
    taskId: string;
    action: string;
    category: string;
    decision: 'approve' | 'deny' | 'modify';
    scope?: Record<string, unknown>;
}
/**
 * MCP Tool output types
 */
export interface SubmitTaskOutput {
    success: boolean;
    bridgeId?: string;
    taskId?: string;
    status?: 'submitted';
    errors?: string[];
}
export interface GetTaskStatusOutput {
    status: 'pending' | 'running' | 'completed' | 'failed' | 'blocked' | 'approval_required' | 'not_found';
    phase?: number;
    phaseName?: string;
    phaseStatus?: 'PENDING' | 'IN_PROGRESS' | 'VERIFIED' | 'BLOCKED';
    currentAction?: string;
    subagentSessionId?: string;
    pendingApprovals?: Array<{
        action: string;
        category: string;
    }>;
    lastCheckpoint?: string;
}
export interface GetTaskResultOutput {
    status: 'pending' | 'completed' | 'failed' | 'blocked' | 'approval_required' | 'not_found';
    verdict?: 'PASS' | 'PARTIAL' | 'FAIL' | 'BLOCKED';
    phasesCompleted?: number;
    phasesTotal?: number;
    evidence?: string[];
    changedFiles?: string[];
    approvals?: Array<{
        action: string;
        category: string;
        status: string;
        decidedAt: string;
    }>;
    blockers?: string[];
    taskStateRef?: string;
}
export interface ApproveActionOutput {
    success: boolean;
    message?: string;
    error?: string;
}
/**
 * Utility functions
 */
export declare function generateId(): string;
export declare function generateBridgeId(): string;
export declare function generateTaskId(): string;
/**
 * Validates a task payload
 */
export declare function validateTaskPayload(payload: TaskPayload): {
    valid: boolean;
    errors: string[];
};
/**
 * Validates a task ID format
 */
export declare function isValidTaskId(taskId: string): boolean;
/**
 * Validates a bridge ID format
 */
export declare function isValidBridgeId(bridgeId: string): boolean;
//# sourceMappingURL=types.d.ts.map