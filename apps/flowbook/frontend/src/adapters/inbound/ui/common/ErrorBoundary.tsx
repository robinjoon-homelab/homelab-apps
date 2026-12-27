import type { ReactNode } from 'react';
import { Component } from 'react';

interface Props {
  /** 바뀌면 깨진 화면을 버리고 다시 그린다. */
  readonly place: string;
  readonly children: ReactNode;
}

interface State {
  readonly brokenAt: string | undefined;
}

/** 화면 하나를 그리다 깨져도 앱의 메뉴와 다른 화면은 남긴다. React는 이 일을 클래스로만 할 수 있다. */
export class ErrorBoundary extends Component<Props, State> {
  override state: State = { brokenAt: undefined };

  static getDerivedStateFromError(): Partial<State> {
    return { brokenAt: '' };
  }

  static getDerivedStateFromProps(props: Props, state: State): State | null {
    if (state.brokenAt === undefined || state.brokenAt === props.place) return null;
    // 처음 깨졌을 때는 자리를 적어 두고, 다른 화면으로 가면 다시 그린다.
    return { brokenAt: state.brokenAt === '' ? props.place : undefined };
  }

  override render(): ReactNode {
    if (this.state.brokenAt === undefined) return this.props.children;
    return (
      <div className="message" role="alert">
        <h2>이 화면을 그리지 못했습니다</h2>
        <p>다른 화면은 위의 메뉴로 열 수 있습니다. 쓰던 댓글은 이 탭에 남아 있습니다.</p>
        <button type="button" onClick={() => window.location.reload()}>
          새로 고침
        </button>
      </div>
    );
  }
}
