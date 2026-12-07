"use strict";
// MCP Server Entry Point
// Exposes LifeSteal Prompt Engine Bridge tools via MCP stdio
Object.defineProperty(exports, "__esModule", { value: true });
const index_js_1 = require("@modelcontextprotocol/sdk/server/index.js");
const stdio_js_1 = require("@modelcontextprotocol/sdk/server/stdio.js");
const types_js_1 = require("@modelcontextprotocol/sdk/types.js");
const adapter_js_1 = require("./adapter.js");
/**
 * MCP Server for LifeSteal Prompt Engine Bridge
 * Exposes 4 tools:
 * - submit_task
 * - get_task_status
 * - get_task_result
 * - approve_action
 */
class LifeStealBridgeServer {
    server;
    constructor() {
        this.server = new index_js_1.Server({
            name: 'lifesteal-prompt-assistant',
            version: '1.0.0'
        }, {
            capabilities: {
                tools: {}
            }
        });
        this.setupToolHandlers();
        this.setupErrorHandling();
    }
    setupToolHandlers() {
        // List available tools
        this.server.setRequestHandler(types_js_1.ListToolsRequestSchema, async () => ({
            tools: [
                {
                    name: 'submit_task',
                    description: 'Submit a new task to the LifeSteal Prompt Engine for execution',
                    inputSchema: {
                        type: 'object',
                        required: ['objective', 'requirements', 'risk'],
                        properties: {
                            objective: {
                                type: 'string',
                                description: 'Short description of the task goal',
                                minLength: 1
                            },
                            requirements: {
                                type: 'array',
                                items: {
                                    type: 'string',
                                    pattern: '^R\\d+$'
                                },
                                description: 'Array of requirement IDs from REQUIREMENTS.md (e.g., ["R4", "R5"])'
                            },
                            risk: {
                                type: 'string',
                                enum: ['LOW', 'MEDIUM', 'HIGH'],
                                description: 'Task risk level'
                            },
                            context: {
                                type: 'object',
                                properties: {
                                    gitStatus: { type: 'string', enum: ['clean', 'dirty'] },
                                    currentBranch: { type: 'string' },
                                    relevantFiles: { type: 'array', items: { type: 'string' } }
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
                            },
                            chatgptSessionId: { type: 'string' },
                            priority: { type: 'string', enum: ['low', 'normal', 'high'] },
                            timeoutMinutes: { type: 'integer', minimum: 1, maximum: 480 }
                        },
                        additionalProperties: false
                    }
                },
                {
                    name: 'get_task_status',
                    description: 'Get real-time status of a running task',
                    inputSchema: {
                        type: 'object',
                        required: ['taskId'],
                        properties: {
                            taskId: {
                                type: 'string',
                                pattern: '^task-[0-9a-f-]{36}$',
                                description: 'Task ID returned from submit_task'
                            }
                        },
                        additionalProperties: false
                    }
                },
                {
                    name: 'get_task_result',
                    description: 'Get the final result of a completed task',
                    inputSchema: {
                        type: 'object',
                        required: ['taskId'],
                        properties: {
                            taskId: {
                                type: 'string',
                                pattern: '^task-[0-9a-f-]{36}$',
                                description: 'Task ID returned from submit_task'
                            }
                        },
                        additionalProperties: false
                    }
                },
                {
                    name: 'approve_action',
                    description: 'Approve or deny a pending action that requires user approval',
                    inputSchema: {
                        type: 'object',
                        required: ['taskId', 'action', 'category', 'decision'],
                        properties: {
                            taskId: {
                                type: 'string',
                                pattern: '^task-[0-9a-f-]{36}$',
                                description: 'Task ID returned from submit_task'
                            },
                            action: {
                                type: 'string',
                                description: 'The action being approved (e.g., "git commit")'
                            },
                            category: {
                                type: 'string',
                                enum: ['GAMEPLAY_CHANGE', 'DESTRUCTIVE_GIT', 'NEW_DEPENDENCY', 'EXTERNAL_SERVICE', 'GIT_COMMIT_PUSH', 'FILE_DELETION', 'FILE_MODIFICATION', 'PHASE_TRANSITION', 'SUBAGENT_SPAWN']
                            },
                            decision: {
                                type: 'string',
                                enum: ['approve', 'deny', 'modify'],
                                description: 'Approval decision'
                            },
                            scope: {
                                type: 'object',
                                description: 'Optional scope details for the approval'
                            }
                        },
                        additionalProperties: false
                    }
                }
            ]
        }));
        // Handle tool calls
        this.server.setRequestHandler(types_js_1.CallToolRequestSchema, async (request) => {
            const { name, arguments: args } = request.params;
            try {
                switch (name) {
                    case 'submit_task':
                        return await this.handleSubmitTask(args);
                    case 'get_task_status':
                        return await this.handleGetTaskStatus(args);
                    case 'get_task_result':
                        return await this.handleGetTaskResult(args);
                    case 'approve_action':
                        return await this.handleApproveAction(args);
                    default:
                        throw new types_js_1.McpError(types_js_1.ErrorCode.MethodNotFound, `Unknown tool: ${name}`);
                }
            }
            catch (error) {
                if (error instanceof types_js_1.McpError)
                    throw error;
                throw new types_js_1.McpError(types_js_1.ErrorCode.InternalError, `Tool execution failed: ${error instanceof Error ? error.message : String(error)}`);
            }
        });
    }
    async handleSubmitTask(args) {
        const result = await adapter_js_1.bridgeAdapter.submitTask(args);
        if (!result.success) {
            return {
                content: [{ type: 'text', text: `Task submission failed: ${result.errors?.join(', ') || 'Unknown error'}` }],
                isError: true
            };
        }
        return {
            content: [{
                    type: 'text',
                    text: JSON.stringify({
                        success: true,
                        bridgeId: result.bridgeId,
                        taskId: result.taskId,
                        status: result.status
                    }, null, 2)
                }]
        };
    }
    async handleGetTaskStatus(args) {
        const result = await adapter_js_1.bridgeAdapter.getTaskStatus({ taskId: args.taskId });
        return {
            content: [{
                    type: 'text',
                    text: JSON.stringify(result, null, 2)
                }]
        };
    }
    async handleGetTaskResult(args) {
        const result = await adapter_js_1.bridgeAdapter.getTaskResult({ taskId: args.taskId });
        return {
            content: [{
                    type: 'text',
                    text: JSON.stringify(result, null, 2)
                }]
        };
    }
    async handleApproveAction(args) {
        const result = await adapter_js_1.bridgeAdapter.approveAction(args);
        if (!result.success) {
            return {
                content: [{ type: 'text', text: `Approval failed: ${result.error || 'Unknown error'}` }],
                isError: true
            };
        }
        return {
            content: [{
                    type: 'text',
                    text: JSON.stringify({ success: true, message: result.message }, null, 2)
                }]
        };
    }
    setupErrorHandling() {
        this.server.onerror = (error) => {
            console.error('[MCP Server Error]', error);
        };
        process.on('SIGINT', async () => {
            await this.server.close();
            process.exit(0);
        });
    }
    async start() {
        const transport = new stdio_js_1.StdioServerTransport();
        await this.server.connect(transport);
        console.error('[LifeSteal Bridge] MCP server started on stdio');
    }
}
// Start the server
const server = new LifeStealBridgeServer();
server.start().catch(console.error);
//# sourceMappingURL=mcp-server.js.map