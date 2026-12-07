import { SubmitTaskInput, GetTaskStatusInput, GetTaskResultInput, ApproveActionInput } from './types';
/**
 * Adapter that reuses existing Phase 5 Bridge file-based APIs
 * Does not duplicate queue, locking, validation or approval logic
 */
export declare class BridgeAdapter {
    private readonly paths;
    private readonly projectRoot;
    constructor(projectRoot?: string);
    private resolvePaths;
    private ensureDirectories;
    /**
     * Submit a task from ChatGPT
     * Reuses: validateTaskPayload, generate IDs, writeJsonFile, acquireLock
     */
    submitTask(input: SubmitTaskInput): Promise<{
        success: boolean;
        bridgeId?: string;
        taskId?: string;
        status?: string;
        errors?: string[];
    }>;
    /**
     * Get task status (real-time)
     */
    getTaskStatus(input: GetTaskStatusInput): Promise<any>;
    /**
     * Get task result (final)
     */
    getTaskResult(input: GetTaskResultInput): Promise<any>;
    /**
     * Approve or deny a pending action
     */
    approveAction(input: ApproveActionInput): Promise<any>;
    private validatePayload;
    private isValidTaskId;
    private writeJsonFileAtomic;
    private readJsonFile;
    private acquireLock;
}
export declare const bridgeAdapter: BridgeAdapter;
//# sourceMappingURL=adapter.d.ts.map