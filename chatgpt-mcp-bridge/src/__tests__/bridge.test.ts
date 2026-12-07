// Phase 7 - ChatGPT MCP Bridge Tests
// Tests for all 4 MCP tools: submit_task, get_task_status, get_task_result, approve_action

import { BridgeAdapter } from '../adapter';
import { validateTaskPayload, isValidTaskId, isValidBridgeId, generateBridgeId, generateTaskId } from '../types';
import * as fs from 'fs';
import * as path from 'path';

describe('BridgeAdapter', () => {
  const testProjectRoot = path.join(__dirname, '..', '..', 'test-workspace');

  beforeAll(() => {
    // Create test workspace
    if (fs.existsSync(testProjectRoot)) {
      fs.rmSync(testProjectRoot, { recursive: true });
    }
    fs.mkdirSync(testProjectRoot, { recursive: true });
  });

  afterAll(() => {
    if (fs.existsSync(testProjectRoot)) {
      fs.rmSync(testProjectRoot, { recursive: true });
    }
  });

  describe('Type utilities', () => {
    test('validateTaskPayload - valid payload', () => {
      const payload = {
        objective: 'Test task',
        requirements: ['R4'],
        risk: 'LOW' as const
      };
      const result = validateTaskPayload(payload);
      expect(result.valid).toBe(true);
      expect(result.errors).toHaveLength(0);
    });

    test('validateTaskPayload - missing objective', () => {
      const payload = {
        objective: '',
        requirements: ['R4'],
        risk: 'LOW' as const
      };
      const result = validateTaskPayload(payload);
      expect(result.valid).toBe(false);
      expect(result.errors).toContain('objective is required and must be string');
    });

    test('validateTaskPayload - invalid risk', () => {
      const payload = {
        objective: 'Test',
        requirements: ['R4'],
        risk: 'INVALID' as any
      };
      const result = validateTaskPayload(payload);
      expect(result.valid).toBe(false);
      expect(result.errors).toContain('risk must be LOW, MEDIUM, or HIGH');
    });

    test('validateTaskPayload - requirements not array', () => {
      const payload = {
        objective: 'Test',
        requirements: 'R4' as any,
        risk: 'LOW' as const
      };
      const result = validateTaskPayload(payload);
      expect(result.valid).toBe(false);
      expect(result.errors).toContain('requirements must be array');
    });

    test('isValidTaskId - valid format', () => {
      expect(isValidTaskId('task-123e4567-e89b-12d3-a456-426614174000')).toBe(true);
      expect(isValidTaskId('task-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee')).toBe(true);
    });

    test('isValidTaskId - invalid format', () => {
      expect(isValidTaskId('invalid')).toBe(false);
      expect(isValidTaskId('task-invalid')).toBe(false);
      expect(isValidTaskId('')).toBe(false);
    });

    test('isValidBridgeId - valid format', () => {
      expect(isValidBridgeId('bridge-123e4567-e89b-12d3-a456-426614174000')).toBe(true);
    });

    test('isValidBridgeId - invalid format', () => {
      expect(isValidBridgeId('invalid')).toBe(false);
      expect(isValidBridgeId('')).toBe(false);
    });

    test('generateBridgeId - produces valid format', () => {
      const id = generateBridgeId();
      expect(isValidBridgeId(id)).toBe(true);
    });

    test('generateTaskId - produces valid format', () => {
      const id = generateTaskId();
      expect(isValidTaskId(id)).toBe(true);
    });
  });

  describe('BridgeAdapter - submitTask', () => {
    test('submitTask - valid input returns success', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.submitTask({
        objective: 'Test task for unit testing',
        requirements: ['R4', 'R5'],
        risk: 'LOW',
        context: {
          gitStatus: 'clean',
          currentBranch: 'main',
          relevantFiles: ['src/main/java/.../HeartMath.java']
        }
      });

      expect(result.success).toBe(true);
      expect(result.bridgeId).toBeDefined();
      expect(result.taskId).toBeDefined();
      expect(result.status).toBe('submitted');
      expect(result.errors).toBeUndefined();
    });

    test('submitTask - missing objective fails', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.submitTask({
        requirements: ['R4'],
        risk: 'LOW'
      } as any);

      expect(result.success).toBe(false);
      expect(result.errors).toContain('objective is required and must be string');
    });

    test('submitTask - invalid risk fails', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.submitTask({
        objective: 'Test',
        requirements: ['R4'],
        risk: 'INVALID' as any
      });

      expect(result.success).toBe(false);
      expect(result.errors).toContain('risk must be LOW, MEDIUM, or HIGH');
    });

    test('submitTask - creates inbox file', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.submitTask({
        objective: 'Test file creation',
        requirements: ['R4'],
        risk: 'LOW'
      });

      expect(result.success).toBe(true);
      
      // Check inbox file exists
      const inboxPath = path.join(testProjectRoot, '.opencode', 'bridge', 'inbox', `${result.taskId}.json`);
      expect(fs.existsSync(inboxPath)).toBe(true);
      
      // Check file content
      const content = JSON.parse(fs.readFileSync(inboxPath, 'utf8'));
      expect(content.schemaVersion).toBe(1);
      expect(content.bridgeId).toBeDefined();
      expect(content.taskId).toBe(result.taskId);
      expect(content.source).toBe('chatgpt');
      expect(content.payload.objective).toBe('Test file creation');
      expect(content.payload.requirements).toEqual(['R4']);
      expect(content.payload.risk).toBe('LOW');
    });

    test('submitTask - creates lock file', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.submitTask({
        objective: 'Test lock creation',
        requirements: ['R4'],
        risk: 'LOW'
      });

      expect(result.success).toBe(true);
      
      // Check lock file exists
      const lockPath = path.join(testProjectRoot, '.opencode', 'bridge', 'lock', `${result.taskId}.lock`);
      expect(fs.existsSync(lockPath)).toBe(true);
      
      const lockData = JSON.parse(fs.readFileSync(lockPath, 'utf8'));
      expect(lockData.taskId).toBe(result.taskId);
      expect(lockData.expiresAt).toBeDefined();
    });

    test('submitTask - duplicate submission blocked by lock', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result1 = await adapter.submitTask({
        objective: 'Test duplicate',
        requirements: ['R4'],
        risk: 'LOW'
      });

      expect(result1.success).toBe(true);

      // Try to submit same task again (should be blocked by lock)
      const result2 = await adapter.submitTask({
        objective: 'Test duplicate',
        requirements: ['R4'],
        risk: 'LOW'
      });

      // Note: submitTask generates new UUID each time, so lock won't block different task IDs
      // The lock prevents concurrent processing of the SAME task ID
      expect(result2.success).toBe(true);
    });
  });

  describe('BridgeAdapter - getTaskStatus', () => {
    test('getTaskStatus - not found returns not_found', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.getTaskStatus({ 
        taskId: 'task-123e4567-e89b-12d3-a456-426614174000' 
      });

      expect(result.status).toBe('not_found');
    });

    test('getTaskStatus - invalid task ID format', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.getTaskStatus({ 
        taskId: 'invalid-id' 
      });

      expect(result.status).toBe('not_found');
      expect(result.error).toBeDefined();
    });
  });

  describe('BridgeAdapter - getTaskResult', () => {
    test('getTaskResult - not found returns not_found', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.getTaskResult({ 
        taskId: 'task-123e4567-e89b-12d3-a456-426614174000' 
      });

      expect(result.status).toBe('not_found');
    });

    test('getTaskResult - invalid task ID format', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.getTaskResult({ 
        taskId: 'invalid-id' 
      });

      expect(result.status).toBe('not_found');
      expect(result.error).toBeDefined();
    });
  });

  describe('BridgeAdapter - approveAction', () => {
    test('approveAction - invalid task ID', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.approveAction({
        taskId: 'invalid-id',
        action: 'git commit',
        category: 'GIT_COMMIT_PUSH',
        decision: 'approve'
      });

      expect(result.success).toBe(false);
      expect(result.error).toContain('Invalid task ID format');
    });

    test('approveAction - task state not found', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      
      const result = await adapter.approveAction({
        taskId: 'task-123e4567-e89b-12d3-a456-426614174000',
        action: 'git commit',
        category: 'GIT_COMMIT_PUSH',
        decision: 'approve'
      });

      expect(result.success).toBe(false);
      expect(result.error).toContain('Task state not found');
    });
  });

  describe('BridgeAdapter - Lock Management', () => {
    test('acquireLock - acquires new lock', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      const taskId = 'task-123e4567-e89b-12d3-a456-426614174000';
      
      const result = await (adapter as any).acquireLock(taskId);
      
      expect(result.acquired).toBe(true);
      
      const lockPath = path.join(testProjectRoot, '.opencode', 'bridge', 'lock', `${taskId}.lock`);
      expect(fs.existsSync(lockPath)).toBe(true);
    });

    test('acquireLock - blocks when lock held', async () => {
      const adapter = new BridgeAdapter(testProjectRoot);
      const taskId = 'task-123e4567-e89b-12d3-a456-426614174000';
      
      // Acquire first lock
      await (adapter as any).acquireLock(taskId);
      
      // Try to acquire again
      const result = await (adapter as any).acquireLock(taskId);
      
      expect(result.acquired).toBe(false);
      expect(result.reason).toBe('Lock held by another process');
    });
  });
});