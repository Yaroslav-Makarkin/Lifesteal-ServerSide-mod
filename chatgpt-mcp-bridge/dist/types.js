"use strict";
// Phase 5 Bridge - Type definitions shared between MCP server and tools
// Derived from the existing Phase 5 Bridge schemas
Object.defineProperty(exports, "__esModule", { value: true });
exports.generateId = generateId;
exports.generateBridgeId = generateBridgeId;
exports.generateTaskId = generateTaskId;
exports.validateTaskPayload = validateTaskPayload;
exports.isValidTaskId = isValidTaskId;
exports.isValidBridgeId = isValidBridgeId;
/**
 * Utility functions
 */
function generateId() {
    return crypto.randomUUID();
}
function generateBridgeId() {
    return 'bridge-' + generateId();
}
function generateTaskId() {
    return 'task-' + generateId();
}
/**
 * Validates a task payload
 */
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
/**
 * Validates a task ID format
 */
function isValidTaskId(taskId) {
    return /^task-[0-9a-f-]{36}$/.test(taskId);
}
/**
 * Validates a bridge ID format
 */
function isValidBridgeId(bridgeId) {
    return /^bridge-[0-9a-f-]{36}$/.test(bridgeId);
}
//# sourceMappingURL=types.js.map