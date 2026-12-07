// Phase 5 Bridge Adapter
// Reuses existing Phase 5 Bridge APIs without duplicating logic

import * as fs from 'fs';
import * as path from 'path';
import * as crypto from 'crypto';
import {
  BridgePaths,
  SubmitTaskInput,
  GetTaskStatusInput,
  GetTaskResultInput,
  ApproveActionInput,
  validateTaskPayload
} from './types';

/**
 * Adapter that reuses existing Phase 5 Bridge file-based APIs
 * Does not duplicate queue, locking, validation or approval logic
 */
export class BridgeAdapter {
  private readonly paths: BridgePaths;
  private readonly projectRoot: string;

  constructor(projectRoot: string = process.cwd()) {
    this.projectRoot = projectRoot;
    this.paths = this.resolvePaths(projectRoot);
    this.ensureDirectories();
  }

  private resolvePaths(projectRoot: string): BridgePaths {
    const BRIDGE_DIR = path.join(projectRoot, '.opencode', 'bridge');
    return {
      BRIDGE_DIR,
      INBOX_DIR: path.join(BRIDGE_DIR, 'inbox'),
      OUTBOX_DIR: path.join(BRIDGE_DIR, 'outbox'),
      STATUS_DIR: path.join(BRIDGE_DIR, 'status'),
      ARCHIVE_DIR: path.join(BRIDGE_DIR, 'archive'),
      LOCK_DIR: path.join(BRIDGE_DIR, 'lock'),
    };
  }

  private ensureDirectories(): void {
    Object.values(this.paths).forEach(dir => {
      if (!fs.existsSync(dir)) {
        fs.mkdirSync(dir, { recursive: true });
      }
    });
  }

  // ============================================================
  // Core Bridge Operations (reusing existing logic)
  // ============================================================

  /**
   * Submit a task from ChatGPT
   * Reuses: validateTaskPayload, generate IDs, writeJsonFile, acquireLock
   */
  async submitTask(input: SubmitTaskInput): Promise<{ success: boolean; bridgeId?: string; taskId?: string; status?: string; errors?: string[] }> {
    const payloadValidation = this.validatePayload(input);
    if (!payloadValidation.valid) {
      return { success: false, errors: payloadValidation.errors };
    }

    const bridgeId = 'bridge-' + crypto.randomUUID();
    const taskId = 'task-' + crypto.randomUUID();

    // Build task file with defaults matching Phase 5 Bridge
    const taskFile = {
      schemaVersion: 1,
      bridgeId,
      taskId,
      submittedAt: new Date().toISOString(),
      source: 'chatgpt',
      payload: {
        ...input,
        context: input.context || {},
        constraints: input.constraints || [
          'No gameplay changes without approval',
          'No destructive git operations',
          'Preserve existing user modifications'
        ],
        approvalRequired: input.approvalRequired || []
      },
      metadata: {
        chatgptSessionId: input.chatgptSessionId,
        priority: input.priority || 'normal',
        timeoutMinutes: input.timeoutMinutes || 60
      }
    };

    // Write to inbox
    const filePath = path.join(this.paths.INBOX_DIR, `${taskId}.json`);
    this.writeJsonFileAtomic(filePath, taskFile);

    // Acquire lock (5 min TTL)
    const lockResult = await this.acquireLock(taskId);
    if (!lockResult.acquired) {
      return { success: false, errors: [lockResult.reason || 'Lock not acquired'] };
    }

    return { success: true, bridgeId, taskId, status: 'submitted' };
  }

  /**
   * Get task status (real-time)
   */
  async getTaskStatus(input: GetTaskStatusInput): Promise<any> {
    if (!this.isValidTaskId(input.taskId)) {
      return { status: 'not_found', error: 'Invalid task ID format' };
    }

    const statusPath = path.join(this.paths.STATUS_DIR, `task-${input.taskId}.json`);
    const status = this.readJsonFile(statusPath);

    if (!status) {
      // Check if result exists (completed)
      const resultPath = path.join(this.paths.OUTBOX_DIR, `result-${input.taskId}.json`);
      const result = this.readJsonFile(resultPath);
      if (result) {
        return {
          status: 'completed',
          verdict: result.result?.verdict,
          phasesCompleted: result.result?.phasesCompleted,
          phasesTotal: result.result?.phasesTotal,
          evidence: result.result?.evidence,
          changedFiles: result.result?.changedFiles,
          approvals: result.result?.approvals,
          blockers: result.result?.blockers
        };
      }
      return { status: 'not_found' };
    }

    return {
      status: 'running',
      phase: status.phase,
      phaseName: status.phaseName,
      phaseStatus: status.phaseStatus,
      currentAction: status.currentAction,
      subagentSessionId: status.subagentSessionId,
      pendingApprovals: status.pendingApprovals,
      lastCheckpoint: status.lastCheckpoint
    };
  }

  /**
   * Get task result (final)
   */
  async getTaskResult(input: GetTaskResultInput): Promise<any> {
    if (!this.isValidTaskId(input.taskId)) {
      return { status: 'not_found', error: 'Invalid task ID format' };
    }

    const resultPath = path.join(this.paths.OUTBOX_DIR, `result-${input.taskId}.json`);
    const result = this.readJsonFile(resultPath);

    if (!result) {
      // Check if task is still in progress
      const statusPath = path.join(this.paths.STATUS_DIR, `task-${input.taskId}.json`);
      const status = this.readJsonFile(statusPath);
      if (status) {
        return { status: 'running' };
      }

      // Check inbox (pending)
      const inboxPath = path.join(this.paths.INBOX_DIR, `task-${input.taskId}.json`);
      if (fs.existsSync(inboxPath)) {
        return { status: 'pending' };
      }

      return { status: 'not_found' };
    }

    return {
      status: 'completed',
      verdict: result.result?.verdict,
      phasesCompleted: result.result?.phasesCompleted,
      phasesTotal: result.result?.phasesTotal,
      evidence: result.result?.evidence,
      changedFiles: result.result?.changedFiles,
      approvals: result.result?.approvals,
      blockers: result.result?.blockers,
      taskStateRef: result.taskStateRef
    };
  }

  /**
   * Approve or deny a pending action
   */
  async approveAction(input: ApproveActionInput): Promise<any> {
    if (!this.isValidTaskId(input.taskId)) {
      return { success: false, error: 'Invalid task ID format' };
    }

    // Load task state to find the approval
    const statePath = path.join(this.projectRoot, '.opencode', 'task-state', `task-${input.taskId}.json`);
    const taskState = this.readJsonFile(statePath);

    if (!taskState) {
      return { success: false, error: 'Task state not found' };
    }

    // Find the pending approval
    const approvalIndex = taskState.approvals.findIndex(
      (a: any) => a.action === input.action && a.category === input.category && a.status === 'pending'
    );

    if (approvalIndex === -1) {
      return { success: false, error: 'No matching pending approval found' };
    }

    const now = new Date().toISOString();
    const approval = taskState.approvals[approvalIndex];

    if (input.decision === 'approve') {
      approval.status = 'granted';
      approval.decidedAt = new Date().toISOString();
      approval.decidedBy = 'user';
      approval.singleUse = true;
      approval.usedAt = now;
    } else if (input.decision === 'deny') {
      approval.status = 'denied';
      approval.decidedAt = now;
      approval.decidedBy = 'user';
    } else if (input.decision === 'modify') {
      approval.status = 'cancelled';
      approval.decidedAt = now;
      approval.decidedBy = 'user';
      // Could add scope modification here
    }

    // Save updated task state
    taskState.updatedAt = new Date().toISOString();
    this.writeJsonFileAtomic(path.join(this.projectRoot, '.opencode', 'task-state', `task-${input.taskId}.json`), taskState);

    return { success: true, message: `Action ${input.decision}d` };
  }

  // ============================================================
  // Utility methods (reusing existing Bridge logic)
  // ============================================================

  private validatePayload(input: SubmitTaskInput): { valid: boolean; errors: string[] } {
    return validateTaskPayload(input);
  }

  private isValidTaskId(taskId: string): boolean {
    return /^task-[0-9a-f-]{36}$/.test(taskId);
  }

  private writeJsonFileAtomic(filePath: string, data: unknown): void {
    const tmpPath = filePath + '.tmp';
    fs.writeFileSync(tmpPath, JSON.stringify(data, null, 2), 'utf8');
    
    // Validate temp file
    JSON.parse(fs.readFileSync(tmpPath, 'utf8'));
    
    // Backup existing
    try {
      fs.copyFileSync(filePath, filePath + '.backup');
    } catch {}
    
    // Atomic rename
    fs.renameSync(tmpPath, filePath);
  }

  private readJsonFile(filePath: string): any {
    try {
      return JSON.parse(fs.readFileSync(filePath, 'utf8'));
    } catch {
      return null;
    }
  }

  private async acquireLock(taskId: string): Promise<{ acquired: boolean; reason?: string }> {
    const lockPath = path.join(this.paths.LOCK_DIR, `${taskId}.lock`);
    
    if (fs.existsSync(lockPath)) {
      const lockData = this.readJsonFile(lockPath);
      if (lockData && lockData.expiresAt) {
        const expires = new Date(lockData.expiresAt);
        if (expires > new Date()) {
          return { acquired: false, reason: 'Lock held by another process' };
        }
      }
    }
    
    const lockData = {
      taskId,
      acquiredAt: new Date().toISOString(),
      expiresAt: new Date(Date.now() + 5 * 60 * 1000).toISOString() // 5 min TTL
    };
    this.writeJsonFileAtomic(lockPath, lockData);
    return { acquired: true };
  }
}

// Export singleton instance
export const bridgeAdapter = new BridgeAdapter();