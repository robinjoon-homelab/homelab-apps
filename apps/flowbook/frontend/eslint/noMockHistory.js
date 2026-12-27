const historyMatchers = new Set([
  'toBeCalled',
  'toBeCalledTimes',
  'toBeCalledWith',
  'toHaveBeenCalled',
  'toHaveBeenCalledTimes',
  'toHaveBeenCalledWith',
  'toHaveBeenNthCalledWith',
  'toHaveBeenLastCalledWith',
  'toHaveBeenCalledOnce',
  'toHaveBeenCalledExactlyOnceWith',
  'toHaveBeenCalledBefore',
  'toHaveBeenCalledAfter',
  'toReturn',
  'toReturnTimes',
  'toReturnWith',
  'toHaveReturned',
  'toHaveReturnedTimes',
  'toHaveReturnedWith',
  'toHaveLastReturnedWith',
  'toHaveNthReturnedWith',
  'toHaveResolved',
  'toHaveResolvedWith',
  'toHaveResolvedTimes',
  'toHaveLastResolvedWith',
  'toHaveNthResolvedWith',
]);

function isVitestDeclaration(declaration) {
  const source = declaration.getSourceFile();
  return source.isDeclarationFile && /\/node_modules\/(vitest|@vitest\/(spy|expect))\//.test(source.fileName);
}

// vi.when(...).calledWith prepares a response. Only the assertion interface reads history.
function isHistoryMember(declaration) {
  if (!isVitestDeclaration(declaration)) return false;
  const owner = declaration.parent.name?.text;
  if (owner === 'MockContext' || owner === 'ChaiMockAssertion') return true;
  return (owner === 'JestAssertion' || owner === 'Assertion') && historyMatchers.has(declaration.name.text);
}

export default {
  meta: {
    type: 'problem',
    schema: [],
    messages: {
      history: 'Vitest 호출 기록 대신 화면, 저장 상태, 반환값 또는 HTTP 대역이 받은 요청을 검증하세요.',
    },
  },
  create(context) {
    const services = context.sourceCode.parserServices;
    const checker = services.program.getTypeChecker();
    function hasVitestType(node, name) {
      const symbol = services.getTypeAtLocation(node).getNonNullableType().getSymbol();
      return symbol?.name === name && symbol.declarations?.some(isVitestDeclaration);
    }
    function check(receiver, key, computed) {
      const name = computed ? services.getTypeAtLocation(key).value : (key.name ?? key.value);
      if (typeof name !== 'string') return;
      const type = services.getTypeAtLocation(receiver).getNonNullableType();
      const property = checker.getPropertyOfType(type, name);
      if (property?.declarations?.some(isHistoryMember)) {
        context.report({ node: key, messageId: 'history' });
      }
    }
    return {
      CallExpression(node) {
        const [actual] = node.arguments;
        if (actual && hasVitestType(actual, 'MockContext') && hasVitestType(node, 'Assertion')) {
          context.report({ node: actual, messageId: 'history' });
        }
      },
      MemberExpression(node) {
        check(node.object, node.property, node.computed);
      },
      'ObjectPattern > Property'(node) {
        check(node.parent, node.key, node.computed);
      },
    };
  },
};
