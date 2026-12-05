import type { FastifyInstance, FastifyPluginAsync } from 'fastify';

export interface HealthResponse {
  status: 'ok';
  service: string;
  version: string;
  environment: string;
  timestamp: string;
}

const healthResponseSchema = {
  type: 'object',
  required: ['status', 'service', 'version', 'environment', 'timestamp'],
  additionalProperties: false,
  properties: {
    status: { type: 'string', enum: ['ok'] },
    service: { type: 'string', minLength: 1 },
    version: { type: 'string', minLength: 1 },
    environment: { type: 'string', minLength: 1 },
    timestamp: { type: 'string', format: 'date-time' },
  },
} as const;

/**
 * Validates that a health response payload satisfies all required fields
 * and invariants before Fastify schema serialization.
 */
function assertValidHealthResponse(payload: HealthResponse): HealthResponse {
  if (
    payload.status !== 'ok' ||
    !payload.service.trim() ||
    !payload.version.trim() ||
    !payload.environment.trim() ||
    Number.isNaN(Date.parse(payload.timestamp))
  ) {
    throw new Error('Invalid health response payload');
  }
  return payload;
}

export const healthRoutes: FastifyPluginAsync = async (app: FastifyInstance) => {
  app.get(
    '/api/v1/health',
    {
      schema: {
        response: {
          200: healthResponseSchema,
        },
      },
    },
    async (): Promise<HealthResponse> => {
      const payload: HealthResponse = {
        status: 'ok',
        service: 'evora-backend',
        version: '0.1.0',
        environment: process.env.NODE_ENV ?? 'development',
        timestamp: new Date().toISOString(),
      };

      return assertValidHealthResponse(payload);
    },
  );
};
