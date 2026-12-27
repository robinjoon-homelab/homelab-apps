package xyz.robinjoon.flowbook.design.application.port.input

/** 이미지를 받지 못한 까닭. 도구가 아니라 업로드 주소로 온 요청에만 답한다. */
sealed class UploadFailure(
    message: String,
) : RuntimeException(message)

/** 업로드 허가가 없거나 이미 썼거나 만료됐다. */
class UploadClosedException : UploadFailure("upload is closed")

/** 올린 파일이 받는 형식의 이미지가 아니다. */
class NotAnImageException : UploadFailure("not an accepted image")
