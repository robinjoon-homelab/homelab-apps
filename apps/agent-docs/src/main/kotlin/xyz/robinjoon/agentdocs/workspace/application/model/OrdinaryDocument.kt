package xyz.robinjoon.agentdocs.workspace.application.model

// 에이전트가 읽기만 하는 일반 문서다. body는 저장된 최신 마크다운이고, searchText는 제목과 본문에서 서식을 뺀 소문자
// 글이다.
data class OrdinaryDocument(
    val head: DocumentHead,
    val body: String,
    val searchText: String,
)
