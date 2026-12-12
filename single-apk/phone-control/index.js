import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

export const name = 'phone-control';
export const inject = ['mcpManager'];

export function apply(ctx) {
  const file = fileURLToPath(new URL('./server.mjs', import.meta.url));
  ctx.mcpManager.register('phone', {
    transport: 'stdio',
    command: process.execPath,
    args: [file],
    cwd: dirname(file),
    env: {
      DSH_PHONE_MCP_TMP: join(process.env.HOME ?? '/root', '.local/share/dsh-go/phone-mcp'),
    },
    startupTimeoutMs: 15_000,
    toolCallTimeoutMs: 60_000,
  });
}
