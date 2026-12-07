// Phase 5 Bridge - File-based handoff protocol implementation
// This is a reference implementation for the ChatGPT ↔ OpenCode bridge

const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const BRIDGE_DIR = path.join(__dirname, '..', '..', '..', 'bridge');
const INBOX_DIR = path.join(BRIDGE_DIR, 'inbox');
const OUTBOX_DIR = path.join(BRIDGE_DIR, 'outbox');
const STATUS_DIR = path.join(BRIDGE_DIR, 'status');
const ARCHIVE_DIR = path.join(BRIDGE_DIR, 'archive');
const LOCK_DIR = path.join(BRIDGE_DIR, 'lock');

// Ensure directories exist
[INBOX_DIR, OUTBOX_DIR, STATUS_DIR, ARCHIVE_DIR, LOCK_DIR].forEach(dir => {
  if (!fs.existsSync(dir)) {
    fs.mkdirSync(dir, { recursive: true });
  }
});

// UUID generation
function generateId() {
  return crypto.randomUUID();
}

function generateBridgeId() {
  return 'bridge-' + generateId();
}

function generateTaskId() {
  return 'task-' + generateId();
}

// Schema validation
function validateTaskPayload(payload) {
  const errors = [];
  
  if (!payload.objective || typeof payload.objective !== 'string') {
    errors.push('objective is required and must be string');
  }
  if (!Array.isArray(payload.requirements)) {
    errors.push('requirements must be array');
  }
  if (payload.risk && !['LOW', 'MEDIUM', 'HIGH'].includes(payload.risk)) {
    errors.push('risk must be LOW, MEDIUM, or HIGH');
  }
  
  return { valid: errors.length === 0, errors };
}

// Write JSON file atomically
function writeJsonFile(filePath, data) {
  const tmpPath = filePath + '.tmp';
  fs.writeFileSync(tmpPath, JSON.stringify(data, null, 2), 'utf8');
  fs.renameSync(tmpPath, filePath);
}

// Read JSON file
function readJsonFile(filePath) {
  try {
    return JSON.parse(fs.readFileSync(filePath, 'utf8'));
  } catch {
    return null;
  }
}

// Lock management
function acquireLock(taskId) {
  const lockPath = path.join(LOCK_DIR, `${taskId}.lock`);
  if (fs.existsSync(lockPath)) {
    const lockData = readJsonFile(lockPath);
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
  writeJsonFile(lockPath, lockData);
  return { acquired: true };
}

function releaseLock(taskId) {
  const lockPath = path.join(LOCK_DIR, `${taskId}.lock`);
  try {
    fs.unlinkSync(lockPath);
  } catch {}
}

// Task submission (ChatGPT side)
function submitTask(payload) {
  const validation = validateTaskPayload(payload);
  if (!validation.valid) {
    return { success: false, errors: validation.errors };
  }
  
  const bridgeId = generateBridgeId();
  const taskId = generateTaskId();
  const now = new Date().toISOString();
  
  const taskFile = {
    schemaVersion: 1,
    bridgeId,
    taskId,
    submittedAt: now,
    source: 'chatgpt',
    payload: {
      ...payload,
      context: payload.context || {},
      constraints: payload.constraints || [
        'No gameplay changes without approval',
        'No destructive git operations',
        'Preserve existing user modifications'
      ],
      approvalRequired: payload.approvalRequired || []
    },
    metadata: {
      chatgptSessionId: payload.chatgptSessionId,
      priority: payload.priority || 'normal',
      timeoutMinutes: payload.timeoutMinutes || 60
    }
  };
  
  const filePath = path.join(INBOX_DIR, `${taskId}.json`);
  writeJsonFile(filePath, taskFile);
  
  const lockResult = acquireLock(taskId);
  if (!lockResult.acquired) {
    return { success: false, errors: [lockResult.reason] };
  }
  
  return { success: true, bridgeId, taskId, status: 'submitted' };
}

// Poll for tasks (OpenCode side)
function pollTasks() {
  const files = fs.readdirSync(INBOX_DIR).filter(f => f.endsWith('.json'));
  const tasks = [];
  
  for (const file of files) {
    const taskId = file.replace('.json', '');
    const taskPath = path.join(INBOX_DIR, file);
    const taskData = readJsonFile(taskPath);
    
    if (!taskData) continue;
    
    // Check lock
    const lockResult = acquireLock(taskId);
    if (!lockResult.acquired) continue;
    
    tasks.push({ taskId, taskData, taskPath });
  }
  
  return tasks;
}

// Write status update
function writeStatus(bridgeId, taskId, statusData) {
  const status = {
    schemaVersion: 1,
    bridgeId,
    taskId,
    updatedAt: new Date().toISOString(),
    ...statusData
  };
  
  const filePath = path.join(STATUS_DIR, `task-${taskId}.json`);
  writeJsonFile(filePath, status);
}

// Write final result
function writeResult(bridgeId, taskId, resultData) {
  const result = {
    schemaVersion: 1,
    bridgeId,
    taskId,
    completedAt: new Date().toISOString(),
    source: 'opencode',
    ...resultData
  };
  
  const filePath = path.join(OUTBOX_DIR, `result-${taskId}.json`);
  writeJsonFile(filePath, result);
  
  // Also update status
  writeStatus(bridgeId, taskId, {
    phase: resultData.phasesCompleted || 0,
    phaseStatus: 'COMPLETED',
    currentAction: 'Task completed'
  });
}

// Archive task
function archiveTask(taskId) {
  const now = new Date().toISOString();
  
  // Archive inbox
  const inboxPath = path.join(INBOX_DIR, `${taskId}.json`);
  if (fs.existsSync(inboxPath)) {
    const archivePath = path.join(ARCHIVE_DIR, `task-${taskId}.json`);
    fs.renameSync(inboxPath, archivePath);
  }
  
  // Archive status
  const statusPath = path.join(STATUS_DIR, `task-${taskId}.json`);
  if (fs.existsSync(statusPath)) {
    const archivePath = path.join(ARCHIVE_DIR, `status-${taskId}.json`);
    fs.renameSync(statusPath, archivePath);
  }
  
  // Release lock
  releaseLock(taskId);
}

// Get result (ChatGPT side)
function getResult(taskId) {
  const filePath = path.join(OUTBOX_DIR, `result-${taskId}.json`);
  return readJsonFile(filePath);
}

// Get status (ChatGPT side)
function getStatus(taskId) {
  const filePath = path.join(STATUS_DIR, `task-${taskId}.json`);
  return readJsonFile(filePath);
}

// Export for use
module.exports = {
  BRIDGE_DIR,
  INBOX_DIR,
  OUTBOX_DIR,
  STATUS_DIR,
  ARCHIVE_DIR,
  LOCK_DIR,
  generateId,
  generateBridgeId,
  generateTaskId,
  validateTaskPayload,
  submitTask,
  pollTasks,
  writeStatus,
  writeResult,
  archiveTask,
  getResult,
  getStatus,
  acquireLock,
  releaseLock
};

// CLI for testing
if (require.main === module) {
  const command = process.argv[2];
  
  if (command === 'submit') {
    const payload = JSON.parse(process.argv[3] || '{}');
    const result = submitTask(payload);
    console.log(JSON.stringify(result, null, 2));
  } else if (command === 'poll') {
    const tasks = pollTasks();
    console.log(JSON.stringify(tasks, null, 2));
  } else if (command === 'result') {
    const taskId = process.argv[3];
    const result = getResult(taskId);
    console.log(JSON.stringify(result, null, 2));
  } else if (command === 'status') {
    const taskId = process.argv[3];
    const status = getStatus(taskId);
    console.log(JSON.stringify(status, null, 2));
  } else if (command === 'complete') {
    const taskId = process.argv[3];
    const resultData = JSON.parse(process.argv[4] || '{}');
    // Mock task data for testing
    const bridgeId = 'bridge-test';
    writeResult(bridgeId, taskId, resultData);
    archiveTask(taskId);
    console.log('Task completed and archived');
  } else {
    console.log('Usage: node bridge.js <submit|poll|result|status|complete> [args...]');
  }
}