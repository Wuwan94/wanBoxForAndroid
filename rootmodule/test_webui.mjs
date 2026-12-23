import assert from 'node:assert/strict';
import test from 'node:test';

import { eventSummary, runAction } from './package/webroot/controller.mjs';

const cli = '/data/adb/modules/wanbox/bin/wanboxctl';

test('WebUI dispatches only fixed status and lifecycle commands', async () => {
  const calls = [];
  const response = await runAction('restart', async command => {
    calls.push(command);
    return { errno: 0, stdout: '{"schemaVersion":1,"ok":true,"state":{"phase":"running"}}', stderr: '' };
  });

  assert.deepEqual(calls, [`${cli} restart`]);
  assert.deepEqual(response, { schemaVersion: 1, ok: true, state: { phase: 'running' } });
});

test('WebUI rejects unknown action names before invoking the privileged bridge', async () => {
  let called = false;
  await assert.rejects(
    runAction('start; rm -rf /', async () => {
      called = true;
      return { errno: 0, stdout: '{}', stderr: '' };
    }),
    error => error.message === 'action_not_allowed',
  );
  assert.equal(called, false);
});

test('WebUI does not expose privileged command stderr to the page', async () => {
  await assert.rejects(
    runAction('stop', async () => ({
      errno: 1,
      stdout: '{"error":"module_operation_failed"}',
      stderr: 'private path and secret material',
    })),
    error => error.message === 'module_operation_failed' && !error.message.includes('secret'),
  );
});

test('WebUI rejects malformed command output with a stable error', async () => {
  await assert.rejects(
    runAction('status', async () => ({ errno: 0, stdout: 'not-json', stderr: '' })),
    error => error.message === 'module_response_invalid',
  );
});

test('WebUI command table contains only the intended read and lifecycle actions', async () => {
  const calls = [];
  for (const [action, expected] of [
    ['status', 'status'],
    ['dashboard', 'dashboard'],
    ['logs', 'logs'],
    ['start', 'start'],
    ['stop', 'stop'],
    ['restart', 'restart'],
  ]) {
    await runAction(action, async command => {
      calls.push(command);
      return { errno: 0, stdout: '{"schemaVersion":1,"ok":true,"state":{"phase":"stopped"}}', stderr: '' };
    });
    assert.equal(calls.at(-1), `${cli} ${expected}`);
  }
  assert.equal(calls.length, 6);
});

test('WebUI treats a failed JSON envelope as an operation failure', async () => {
  await assert.rejects(
    runAction('start', async () => ({
      errno: 0,
      stdout: '{"ok":false,"error":"start_failed","state":{}}',
      stderr: '',
    })),
    error => error.message === 'module_operation_failed',
  );
});

test('WebUI rejects structurally incomplete status responses', async () => {
  await assert.rejects(
    runAction('status', async () => ({ errno: 0, stdout: '{"schemaVersion":1,"ok":true}', stderr: '' })),
    error => error.message === 'module_response_invalid',
  );
});

test('WebUI rejects a successful envelope with an empty or malformed state phase', async () => {
  for (const state of [{}, { phase: 7 }, { phase: '' }]) {
    await assert.rejects(
      runAction('status', async () => ({
        errno: 0,
        stdout: JSON.stringify({ schemaVersion: 1, ok: true, state }),
        stderr: '',
      })),
      error => error.message === 'module_response_invalid',
    );
  }
});

test('WebUI rejects successful envelopes missing schemaVersion or ok', async () => {
  for (const envelope of [
    { ok: true, state: { phase: 'running' } },
    { schemaVersion: 1, state: { phase: 'running' } },
  ]) {
    await assert.rejects(
      runAction('status', async () => ({ errno: 0, stdout: JSON.stringify(envelope), stderr: '' })),
      error => error.message === 'module_response_invalid',
    );
  }
});

test('WebUI rejects schema versions newer than the known upper bound', async () => {
  await assert.rejects(
    runAction('status', async () => ({
      errno: 0,
      stdout: JSON.stringify({ schemaVersion: 2, ok: true, state: { phase: 'running' } }),
      stderr: '',
    })),
    error => error.message === 'module_response_invalid',
  );
});

test('WebUI state view keeps only fixed display fields and the newest forty events', async () => {
  const { stateView } = await import('./package/webroot/controller.mjs');
  const events = Array.from({ length: 45 }, (_, index) => ({ time: index + 1, code: `event-${index + 1}` }));
  const view = stateView({
    phase: 'running',
    health: 'degraded',
    profileName: '<img src=x onerror=alert(1)>',
    runningRevision: '0123456789abcdef',
    retryCount: 2,
    events,
    privateField: 'must not render',
  });

  assert.equal(view.phase, 'running');
  assert.equal(view.health, 'degraded');
  assert.equal(view.profile, '<img src=x onerror=alert(1)>');
  assert.equal(view.revision, '0123456789ab');
  assert.equal(view.retryCount, '2');
  assert.equal(view.events.length, 40);
  assert.equal(view.events[0].code, 'event-6');
  assert.equal(view.events.at(-1).code, 'event-45');
  assert.equal(Object.hasOwn(view, 'privateField'), false);
});

test('WebUI event export summary keeps only time and code for the newest forty events', () => {
  const events = Array.from({ length: 45 }, (_, index) => ({
    time: index + 1,
    code: `event-${index + 1}`,
    privateField: `secret-${index + 1}`,
  }));
  const summary = eventSummary({ events });

  assert.equal(summary.length, 40);
  assert.deepEqual(summary[0], { time: 6, code: 'event-6' });
  assert.deepEqual(summary.at(-1), { time: 45, code: 'event-45' });
  assert.deepEqual(Object.keys(summary[0]).sort(), ['code', 'time']);
});

async function openWebUI(context, manager, overrides = {}) {
  const element = (dataset = {}) => ({
    disabled: false, dataset, textContent: '', children: [],
    addEventListener(type, listener) { this[type] = listener; },
    replaceChildren() { this.children = []; },
    append(...children) { this.children.push(...children); },
  });
  const actionButtons = ['logs', 'start', 'stop', 'restart'].map(action => element({ action }));
  const nodes = new Map();
  const document = {
    getElementById(id) {
      if (!nodes.has(id)) nodes.set(id, element());
      return nodes.get(id);
    },
    querySelectorAll(selector) {
      assert.equal(selector, '[data-action]');
      return actionButtons;
    },
    createElement: () => element(),
    ...overrides,
  };
  const originals = ['document', 'ksu'].map(key => [key, Object.getOwnPropertyDescriptor(globalThis, key)]);
  context.after(() => {
    for (const [key, descriptor] of originals) {
      if (descriptor) Object.defineProperty(globalThis, key, descriptor);
      else delete globalThis[key];
    }
  });
  globalThis.document = document;
  if (manager === undefined) delete globalThis.ksu;
  else globalThis.ksu = manager;
  await import(`./package/webroot/app.mjs?test=${encodeURIComponent(context.name)}`);
  return { nodes, buttons: [...actionButtons, nodes.get('export-events')] };
}

test('WebUI without a manager fails closed and disables every action', async context => {
  const { nodes, buttons } = await openWebUI(context, undefined);
  assert.match(nodes.get('runtime-message').textContent, /未检测到兼容/);
  assert.ok(buttons.every(button => button.disabled));
});

test('WebUI uses the injected manager to load logs and releases each callback', async context => {
  const commands = [];
  const callbackNames = [];
  const manager = {
    exec(command, options, callbackName) {
      assert.equal(this, manager);
      assert.deepEqual(JSON.parse(options), {});
      assert.match(callbackName, /^[A-Za-z_$][\w$]*$/);
      assert.equal(typeof globalThis[callbackName], 'function');
      commands.push(command);
      callbackNames.push(callbackName);
      queueMicrotask(() => globalThis[callbackName](0,
        '{"schemaVersion":1,"ok":true,"state":{"phase":"running"}}', ''));
    },
  };
  const { nodes, buttons } = await openWebUI(context, manager);
  assert.deepEqual(commands, [`${cli} logs`]);
  assert.match(nodes.get('runtime-message').textContent, /已连接管理器/);
  assert.equal(nodes.get('phase-badge').dataset.phase, 'running');
  assert.ok(buttons.every(button => !button.disabled));
  await buttons[0].click();
  assert.deepEqual(commands, [`${cli} logs`, `${cli} logs`]);
  assert.equal(new Set(callbackNames).size, 2);
  assert.ok(callbackNames.every(name => !Object.hasOwn(globalThis, name)));
});

// ---- 生命周期：perform() 与 exportEvents() 双向交错 ----

const OK_STATE = '{"schemaVersion":1,"ok":true,"state":{"phase":"running","events":[{"time":1,"code":"started","privateField":"secret-x"}]}}';
const CALLBACK_PREFIX = '__wanboxWebUIExec';
const flush = async () => { for (let i = 0; i < 5; i += 1) await new Promise(resolve => setImmediate(resolve)); };
const leftoverCallbacks = () => Object.keys(globalThis).filter(key => key.startsWith(CALLBACK_PREFIX));

// 可编排的管理器桥接 stub：每次 exec 依次取一个行为；默认挂起，由测试手动回调。
// 回调方式模拟 KernelSU 的 evaluateJavascript：页面已删除回调时静默丢弃并记为迟到。
function scriptedManager() {
  const calls = [];
  const plan = [];
  const manager = {
    calls,
    plan,
    exec(command, options, callbackName) {
      const call = {
        command,
        callbackName,
        late: false,
        reply(errno, stdout = OK_STATE, stderr = '') {
          if (typeof globalThis[callbackName] === 'function') globalThis[callbackName](errno, stdout, stderr);
          else call.late = true;
        },
      };
      calls.push(call);
      const step = plan.shift() ?? 'defer';
      if (step === 'sync-ok') call.reply(0);
      else if (step === 'sync-fail') call.reply(1, '{"ok":false}', 'secret stderr token');
      else if (step === 'throw') throw new Error('bridge exploded with secret token');
    },
  };
  return manager;
}

async function openLifecycleWebUI(context) {
  context.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: Date.UTC(2026, 10, 29, 8, 0, 0) });
  const downloads = [];
  const originalCreate = URL.createObjectURL;
  const originalRevoke = URL.revokeObjectURL;
  const revoked = [];
  URL.createObjectURL = blob => { downloads.push({ blob }); return `blob:test-${downloads.length}`; };
  URL.revokeObjectURL = url => { revoked.push(url); };
  context.after(() => {
    URL.createObjectURL = originalCreate;
    URL.revokeObjectURL = originalRevoke;
    for (const key of leftoverCallbacks()) delete globalThis[key];
  });
  const manager = scriptedManager();
  manager.plan.push('sync-ok'); // 首屏 logs 立即成功
  const page = await openWebUI(context, manager, {
    createElement: () => ({
      textContent: '', children: [], className: '',
      append(...children) { this.children.push(...children); },
      click() { downloads.at(-1).clicked = { href: this.href, download: this.download }; },
    }),
  });
  manager.calls.length = 0;
  const [logs, start, stop, restart, exportButton] = page.buttons;
  return { ...page, manager, downloads, revoked, logs, start, stop, restart, exportButton };
}

const message = page => page.nodes.get('operation-message').textContent;
const allDisabled = page => page.buttons.every(button => button.disabled);
const allEnabled = page => page.buttons.every(button => !button.disabled);

// 同步回调或抛错时，bridge 已在 exec 内结束；只需让 Promise 链跑完。
async function settleImmediately(page) {
  page.manager.calls.forEach(call => { call.done = true; });
  await flush();
}

// 让当前进行中的操作按指定结果结束；返回时页面应已恢复。
const outcomes = {
  success: {
    plan: [],
    async settle(page) {
      // perform(start) 需 start + logs 两步；exportEvents 只需 logs 一步。
      while (page.manager.calls.some(call => !call.done)) {
        const call = page.manager.calls.find(item => !item.done);
        call.done = true;
        call.reply(0);
        await flush();
      }
    },
    finalPattern: /已完成|已导出/,
  },
  nonzero: {
    plan: [],
    async settle(page) {
      const call = page.manager.calls.find(item => !item.done);
      call.done = true;
      call.reply(1, '{"ok":false}', 'secret stderr token');
      await flush();
    },
    finalPattern: /模块操作失败/,
  },
  'sync-callback-success': {
    plan: ['sync-ok', 'sync-ok'],
    settle: settleImmediately,
    finalPattern: /已完成|已导出/,
  },
  'sync-callback-failure': {
    plan: ['sync-fail'],
    settle: settleImmediately,
    finalPattern: /模块操作失败/,
  },
  throws: {
    plan: ['throw'],
    settle: settleImmediately,
    finalPattern: /模块操作失败/,
  },
  timeout: {
    plan: [],
    async settle(page, context) {
      context.mock.timers.tick(59_999);
      await flush();
      assert.ok(allDisabled(page), '59.999 秒时仍应保持忙态');
      context.mock.timers.tick(1);
      await flush();
      const call = page.manager.calls.find(item => !item.done);
      call.done = true;
      call.reply(0); // 超时后迟到的回调不得复活旧操作
      assert.equal(call.late, true);
      await flush();
    },
    finalPattern: /模块操作失败/,
  },
};

const directions = {
  'perform 进行中点导出与其他动作': {
    first: page => page.start,
    others: page => [page.exportButton, page.logs, page.stop, page.restart, page.start],
    firstCommand: `${cli} start`,
    busyPattern: /正在启动/,
  },
  '导出进行中点启停与刷新': {
    first: page => page.exportButton,
    others: page => [page.start, page.stop, page.restart, page.logs, page.exportButton],
    firstCommand: `${cli} logs`,
    busyPattern: /正在读取有界事件/,
  },
};

for (const [directionName, direction] of Object.entries(directions)) {
  for (const [outcomeName, outcome] of Object.entries(outcomes)) {
    test(`WebUI 生命周期：${directionName}（${outcomeName}）共享 busy 并恢复`, async context => {
      const page = await openLifecycleWebUI(context);
      assert.ok(allEnabled(page));
      page.manager.plan.push(...outcome.plan);

      const firstRun = direction.first(page).click();
      // 不等待第一个操作：立即点击其余按钮（含自身），均须被拒绝且不触发桥接。
      const reentrant = direction.others(page).map(button => button.click());
      assert.deepEqual(page.manager.calls.map(call => call.command), [direction.firstCommand]);
      assert.ok(allDisabled(page), '进行中所有按钮都应禁用');
      assert.match(message(page), direction.busyPattern);

      await outcome.settle(page, context);
      await Promise.all([firstRun, ...reentrant]);

      assert.ok(allEnabled(page), '结束后所有按钮应恢复可用');
      assert.match(message(page), outcome.finalPattern);
      assert.doesNotMatch(message(page), /secret|token|stderr/);
      assert.deepEqual(leftoverCallbacks(), [], '结束后不得残留全局回调');
      const expectedDownloads = outcomeName.includes('success') && direction.firstCommand.endsWith('logs') ? 1 : 0;
      assert.equal(page.downloads.length, expectedDownloads);

      // 恢复后另一类操作可以立即执行（busy 已释放），并同样清理回调。
      const callsBefore = page.manager.calls.length;
      page.manager.plan.length = 0;
      page.manager.plan.push('sync-ok', 'sync-ok');
      await direction.others(page)[0].click();
      await flush();
      assert.ok(page.manager.calls.length > callsBefore, '恢复后的下一次操作应调用桥接');
      assert.ok(allEnabled(page));
      assert.deepEqual(leftoverCallbacks(), []);
    });
  }
}

test('WebUI 导出只包含有界事件字段，并使用可控时钟的导出时间', async context => {
  const page = await openLifecycleWebUI(context);
  page.manager.plan.push('sync-ok');
  await page.exportButton.click();
  await flush();
  assert.equal(page.downloads.length, 1);
  const payload = JSON.parse(await page.downloads[0].blob.text());
  assert.equal(payload.exportedAt, '2026-11-29T08:00:00.000Z');
  assert.deepEqual(payload.events, [{ time: 1, code: 'started' }]);
  assert.deepEqual(page.downloads[0].clicked, { href: 'blob:test-1', download: 'wanbox-events.json' });
  assert.deepEqual(page.revoked, ['blob:test-1']);
  assert.ok(allEnabled(page));
});

test('WebUI 桥接对象缺少 exec 时同样全部禁用且不调用任何命令', async context => {
  const { nodes, buttons } = await openWebUI(context, { exec: 'not-a-function' });
  assert.match(nodes.get('runtime-message').textContent, /未检测到兼容/);
  assert.ok(buttons.every(button => button.disabled));
  await Promise.all(buttons.map(button => button.click()));
  assert.ok(buttons.every(button => button.disabled));
  assert.deepEqual(leftoverCallbacks(), []);
});
