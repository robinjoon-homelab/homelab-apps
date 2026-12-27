package xyz.robinjoon.flowbook.design.domain.thread

/** 댓글을 단 자리가 그 뒤로 어떻게 됐는지. 저장하면 흐름을 고칠 때마다 모든 댓글을 고쳐야 해서 볼 때마다 견준다. */
enum class TargetState {
    SAME,
    CHANGED,
    DELETED,
}
