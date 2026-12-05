import { buildApp } from './app.js';

const DEFAULT_PORT = 3000;
const DEFAULT_HOST = '0.0.0.0';

function parsePort(rawPort: string | undefined): number {
  if (!rawPort) {
    return DEFAULT_PORT;
  }
  const parsed = Number.parseInt(rawPort, 10);
  if (!Number.isInteger(parsed) || parsed <= 0 || parsed > 65535) {
    throw new Error(`Invalid PORT environment variable: ${rawPort}`);
  }
  return parsed;
}

async function start(): Promise<void> {
  const port = parsePort(process.env.PORT);
  const host = process.env.HOST ?? DEFAULT_HOST;
  const app = buildApp({ logger: true });

  const shutdown = async (signal: string) => {
    app.log.info({ signal }, 'Shutting down EVORA backend');
    try {
      await app.close();
      process.exit(0);
    } catch (error) {
      app.log.error(error, 'Error during server shutdown');
      process.exit(1);
    }
  };

  process.on('SIGINT', () => void shutdown('SIGINT'));
  process.on('SIGTERM', () => void shutdown('SIGTERM'));

  try {
    await app.listen({ port, host });
  } catch (error) {
    app.log.error(error, 'Failed to start EVORA backend');
    process.exit(1);
  }
}

void start();
