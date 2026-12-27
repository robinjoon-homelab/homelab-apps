const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** 방금, 5분 전, 어제처럼 읽는 시간. 일주일이 넘으면 날짜로 적는다. */
export function relativeTime(at: string, now: number): string {
  const time = Date.parse(at);
  if (Number.isNaN(time)) return at;
  const elapsed = now - time;
  // 서버와 이 기기의 시계가 조금 다르면 방금 쓴 댓글이 미래로 보인다.
  if (Math.abs(elapsed) < MINUTE) return '방금';
  if (elapsed < 0) return dateText(time, now);
  if (elapsed < HOUR) return `${Math.floor(elapsed / MINUTE)}분 전`;
  if (elapsed < DAY) return `${Math.floor(elapsed / HOUR)}시간 전`;
  if (elapsed < 7 * DAY) return `${Math.floor(elapsed / DAY)}일 전`;
  return dateText(time, now);
}

function dateText(time: number, now: number): string {
  const date = new Date(time);
  const sameYear = date.getFullYear() === new Date(now).getFullYear();
  return `${sameYear ? '' : `${date.getFullYear()}년 `}${date.getMonth() + 1}월 ${date.getDate()}일`;
}
