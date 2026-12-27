const STORAGE_KEY = 'return-place';

/*
 * 로그인하고 오면 서버는 늘 첫 화면으로 보낸다. 돌아갈 주소를 서버에 넘기면 다른 사이트로 보내는 데 쓰일 수 있어서, 보던
 * 자리는 이 탭에만 적어 둔다.
 */
export function rememberPlace(): void {
  try {
    window.sessionStorage.setItem(STORAGE_KEY, window.location.pathname + window.location.search);
  } catch {
    // 저장소를 쓸 수 없으면 첫 화면에서 다시 찾아간다.
  }
}

/** 화면을 그리기 전에 부른다. 적어 둔 자리는 한 번만 쓴다. */
export function restorePlace(): void {
  try {
    const place = window.sessionStorage.getItem(STORAGE_KEY);
    window.sessionStorage.removeItem(STORAGE_KEY);
    if (place !== null && window.location.pathname === '/') window.history.replaceState(null, '', place);
  } catch {
    // 저장소를 쓸 수 없으면 열린 주소를 그대로 쓴다.
  }
}
