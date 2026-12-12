import { ESLint } from 'eslint';
import { describe, expect, it } from 'vitest';

const eslint = new ESLint();

async function lint(source: string, filePath = 'src/test-support/noMockHistory.test.ts') {
  // Use this project's real test path so the parser can resolve Vitest types and the flat config applies.
  const [result] = await eslint.lintText(source, { filePath });
  if (!result) throw new Error('No ESLint result');
  return result.messages.map(({ ruleId, line }) => [ruleId, line]);
}

describe('test source ESLint configuration', { timeout: 30_000 }, () => {
  it('applies the rule to adjacent tests and leaves the production module alone', async () => {
    const source = `import { expect, vi } from 'vitest';
      expect(vi.fn()).toHaveBeenCalled();`;
    expect(await lint(source, 'src/domain/space/permission.test.ts')).toEqual([
      ['agent-docs/no-mock-history', 2],
    ]);
    expect(await lint(source, 'src/domain/space/permission.ts')).toEqual([]);
  });

  it('allows setup, unrelated methods and the public HTTP request received by a fake', async () => {
    expect(
      await lint(`import { expect, vi } from 'vitest';
      const business = { toHaveBeenCalled: () => true, mock: { calls: 3 } };
      expect(business.toHaveBeenCalled()).toBe(true);
      expect(business.mock.calls).toBe(3);
      const shadow = { expect: () => business };
      shadow.expect().toHaveBeenCalled();
      vi.spyOn(HTMLElement.prototype, 'offsetWidth', 'get').mockReturnValue(390);
      const load = vi.fn<() => Promise<string>>().mockResolvedValue('ready');
      vi.when(load).calledWith().thenResolve('done');
      const received: Request[] = [];
      const transport = vi.fn((request: Request) => {
        received.push(request);
        return Promise.resolve(new Response());
      });
      await transport(new Request('https://example.test/documents', { method: 'POST' }));
      expect(received[0]?.method).toBe('POST');
    `),
    ).toEqual([]);
  });

  it('rejects Vitest matchers including aliases, negation, order and Chai chains', async () => {
    expect(
      await lint(`import { expect as check, vi } from 'vitest';
      const save = vi.fn();
      check(save).not.toHaveBeenCalledWith('draft');
      check(save).toHaveBeenCalledTimes(1);
      check(save).toHaveBeenCalledBefore(vi.fn());
      check(save)['toHaveBeenCalledExactlyOnceWith']('draft');
      check(save).to.have.been.calledOnce.and.toBeDefined();
      check(save).toHaveNthReturnedWith(2, false);
      check(save).toHaveResolvedWith(true);
    `),
    ).toEqual([3, 4, 5, 6, 7, 8, 9].map((line) => ['agent-docs/no-mock-history', line]));
  });

  it('rejects reads of typed records through computed, renamed and destructured properties', async () => {
    expect(
      await lint(`import * as v from 'vitest';
      const spy = v.vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect');
      const history = spy.mock;
      const field = 'calls';
      v.expect(history[field]).toHaveLength(2);
      v.expect(spy.mock.lastCall).toBeDefined();
      const { invocationCallOrder: order } = history;
      v.expect(order).toEqual([1]);
      v.expect(spy.mock.results).toEqual([]);
      v.expect(history).toMatchObject({ calls: [] });
    `),
    ).toEqual([5, 6, 7, 9, 10].map((line) => ['agent-docs/no-mock-history', line]));
  });
});
