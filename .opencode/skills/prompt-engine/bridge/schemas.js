// Phase 5 Bridge - JSON Schemas for validation
// These schemas define the exact structure for task submission, status, and results

const schemas = {
  // Task submission from ChatGPT
  taskSubmission: {
    type: 'object',
    required: ['schemaVersion', 'bridgeId', 'taskId', 'submittedAt', 'source', 'payload'],
    properties: {
      schemaVersion: { type: 'integer', const: 1 },
      bridgeId: { type: 'string', pattern: '^bridge-[0-9a-f-]{36}$' },
      taskId: { type: 'string', pattern: '^task-[0-9a-f-]{36}$' },
      submittedAt: { type: 'string', format: 'date-time' },
      source: { type: 'string', const: 'chatgpt' },
      payload: {
        type: 'object',
        required: ['objective', 'requirements', 'risk'],
        properties: {
          objective: { type: 'string', minLength: 1 },
          requirements: { 
            type: 'array', 
            items: { type: 'string', pattern: '^R\\d+$' } 
          },
          risk: { type: 'string', enum: ['LOW', 'MEDIUM', 'HIGH'] },
          context: {
            type: 'object',
            properties: {
              gitStatus: { type: 'string', enum: ['clean', 'dirty'] },
              currentBranch: { type: 'string' },
              relevantFiles: { 
                type: 'array', 
                items: { type: 'string' } 
              }
            }
          },
          constraints: {
            type: 'array',
            items: { type: 'string' }
          },
          approvalRequired: {
            type: 'array',
            items: { 
              type: 'string', 
              enum: ['GAMEPLAY_CHANGE', 'DESTRUCTIVE_GIT', 'NEW_DEPENDENCY', 'EXTERNAL_SERVICE', 'GIT_COMMIT_PUSH', 'FILE_DELETION', 'FILE_MODIFICATION', 'PHASE_TRANSITION', 'SUBAGENT_SPAWN']
            }
          }
        }
      },
      metadata: {
        type: 'object',
        properties: {
          chatgptSessionId: { type: 'string' },
          priority: { type: 'string', enum: ['low', 'normal', 'high'] },
          timeoutMinutes: { type: 'integer', minimum: 1, maximum: 480 }
        }
      }
    }
  },

  // Execution result from OpenCode
  executionResult: {
    type: 'object',
    required: ['schemaVersion', 'bridgeId', 'taskId', 'completedAt', 'source', 'status', 'result'],
    properties: {
      schemaVersion: { type: 'integer', const: 1 },
      bridgeId: { type: 'string', pattern: '^bridge-[0-9a-f-]{36}$' },
      taskId: { type: 'string', pattern: '^task-[0-9a-f-]{36}$' },
      completedAt: { type: 'string', format: 'date-time' },
      source: { type: 'string', const: 'opencode' },
      status: { type: 'string', enum: ['COMPLETED', 'FAILED', 'BLOCKED', 'APPROVAL_REQUIRED'] },
      result: {
        type: 'object',
        required: ['verdict', 'phasesCompleted', 'phasesTotal', 'evidence', 'changedFiles', 'approvals', 'blockers'],
        properties: {
          verdict: { type: 'string', enum: ['PASS', 'PARTIAL', 'FAIL', 'BLOCKED'] },
          phasesCompleted: { type: 'integer', minimum: 0 },
          phasesTotal: { type: 'integer', minimum: 1 },
          evidence: { 
            type: 'array', 
            items: { type: 'string' } 
          },
          changedFiles: { 
            type: 'array', 
            items: { type: 'string' } 
          },
          approvals: {
            type: 'array',
            items: {
              type: 'object',
              required: ['action', 'category', 'status', 'decidedAt'],
              properties: {
                action: { type: 'string' },
                category: { 
                  type: 'string', 
                  enum: ['GAMEPLAY_CHANGE', 'DESTRUCTIVE_GIT', 'NEW_DEPENDENCY', 'EXTERNAL_SERVICE', 'GIT_COMMIT_PUSH', 'FILE_DELETION', 'FILE_MODIFICATION', 'PHASE_TRANSITION', 'SUBAGENT_SPAWN']
                },
                status: { type: 'string', enum: ['pending', 'granted', 'denied', 'cancelled', 'expired'] },
                decidedAt: { type: 'string', format: 'date-time' }
              }
            }
          },
          blockers: { 
            type: 'array', 
            items: { type: 'string' } 
          }
        }
      },
      taskStateRef: { type: 'string' }
    }
  },

  // Real-time status update
  statusUpdate: {
    type: 'object',
    required: ['schemaVersion', 'bridgeId', 'taskId', 'updatedAt', 'phase', 'phaseName', 'phaseStatus'],
    properties: {
      schemaVersion: { type: 'integer', const: 1 },
      bridgeId: { type: 'string', pattern: '^bridge-[0-9a-f-]{36}$' },
      taskId: { type: 'string', pattern: '^task-[0-9a-f-]{36}$' },
      updatedAt: { type: 'string', format: 'date-time' },
      phase: { type: 'integer', minimum: 1 },
      phaseName: { type: 'string' },
      phaseStatus: { type: 'string', enum: ['PENDING', 'IN_PROGRESS', 'VERIFIED', 'BLOCKED'] },
      currentAction: { type: 'string' },
      subagentSessionId: { type: 'string' },
      pendingApprovals: {
        type: 'array',
        items: {
          type: 'object',
          required: ['action', 'category'],
          properties: {
            action: { type: 'string' },
            category: { 
              type: 'string', 
              enum: ['GAMEPLAY_CHANGE', 'DESTRUCTIVE_GIT', 'NEW_DEPENDENCY', 'EXTERNAL_SERVICE', 'GIT_COMMIT_PUSH', 'FILE_DELETION', 'FILE_MODIFICATION', 'PHASE_TRANSITION', 'SUBAGENT_SPAWN']
            }
          }
        }
      },
      lastCheckpoint: { type: 'string', format: 'date-time' }
    }
  }
};

// Simple validator (no external dependency)
function validate(schema, data) {
  const errors = [];
  
  function checkRequired(obj, required, path) {
    for (const field of required) {
      if (!(field in obj)) {
        errors.push(`${path}.${field} is required`);
      }
    }
  }
  
  function checkType(obj, field, expectedType, path) {
    if (field in obj && typeof obj[field] !== expectedType) {
      errors.push(`${path}.${field} must be ${expectedType}`);
    }
  }
  
  function checkEnum(obj, field, allowedValues, path) {
    if (field in obj && !allowedValues.includes(obj[field])) {
      errors.push(`${path}.${field} must be one of: ${allowedValues.join(', ')}`);
    }
  }
  
  function checkPattern(obj, field, pattern, path) {
    if (field in obj && !pattern.test(obj[field])) {
      errors.push(`${path}.${field} does not match pattern`);
    }
  }
  
  function checkFormat(obj, field, format, path) {
    if (field in obj && format === 'date-time') {
      const date = new Date(obj[field]);
      if (isNaN(date.getTime()) || date.toISOString() !== obj[field]) {
        errors.push(`${path}.${field} must be valid ISO8601`);
      }
    }
  }
  
  // Validate against schema
  if (schema.required) checkRequired(data, schema.required, '');
  
  if (schema.properties) {
    for (const [field, propSchema] of Object.entries(schema.properties)) {
      const fieldPath = field;
      
      if (propSchema.type === 'object' && data[field]) {
        // Recursive validation for nested objects
        if (propSchema.required) checkRequired(data[field], propSchema.required, fieldPath);
        if (propSchema.properties) {
          for (const [nestedField, nestedSchema] of Object.entries(propSchema.properties)) {
            const nestedPath = `${fieldPath}.${nestedField}`;
            if (nestedSchema.type) checkType(data[field], nestedField, nestedSchema.type, fieldPath);
            if (nestedSchema.enum) checkEnum(data[field], nestedField, nestedSchema.enum, fieldPath);
            if (nestedSchema.format) checkFormat(data[field], nestedField, nestedSchema.format, fieldPath);
          }
        }
      } else if (propSchema.type === 'array' && Array.isArray(data[field])) {
        if (propSchema.items && propSchema.items.enum) {
          for (const item of data[field]) {
            if (!propSchema.items.enum.includes(item)) {
              errors.push(`${fieldPath} contains invalid value: ${item}`);
            }
          }
        }
      } else {
        if (propSchema.type) checkType(data, field, propSchema.type, '');
        if (propSchema.enum) checkEnum(data, field, propSchema.enum, '');
        if (propSchema.format) checkFormat(data, field, propSchema.format, '');
        if (propSchema.pattern) checkPattern(data, field, new RegExp(propSchema.pattern), '');
      }
    }
  }
  
  return { valid: errors.length === 0, errors };
}

module.exports = { schemas, validate };