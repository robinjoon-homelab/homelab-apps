// 제목과 링크는 그대로 두고 불러오지 못한 장식 이미지의 자리만 접는다.
document.querySelectorAll("img[data-cover]").forEach((image) => {
    const discard = () => (image.closest(".nb-post-thumb") || image).remove();
    image.addEventListener("error", discard, { once: true });
    if (image.complete && image.naturalWidth === 0) discard();
});
