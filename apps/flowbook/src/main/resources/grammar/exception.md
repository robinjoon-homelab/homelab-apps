# exception
Draw by hand, inside a screen or state body, only when no part of the kit fits:
<exception reason="why no part fits" tried="table chart"><vector d="M0 30L40 12"/><text>42</text></exception>
reason and tried are required; tried lists the part ids you looked at. el, go and hidden work as on parts.
Pieces, side by side, with nothing inside them but the words of text:
- <text>words</text>
- <image src="asset id"/>: upload the file first with the upload tool
- <icon d=""/>: an svg path on a 24x24 grid. <vector d=""/>: an svg path in px
- <shape form="circle 40"/>, or ellipse 60 40, rect 60 40 8, line 60
- <box size="240 80 8"/>: width height radius
Every visible piece counts: at most 1 in 10 of visible parts plus pieces. Layout parts and empty parts do not count.
The same drawing on a second screen is a warning, on a third a rejection. Make it a part of the kit.

EXEMPTION_REASON_MISSING. EXEMPTION_REVIEW_MISSING: tried is empty. EXEMPTION_EMPTY: a piece has no content.
UNKNOWN_PIECE: not one of values, or a tag inside a piece. PIECE_INVALID: the piece cannot be drawn from this value. ASSET_MISSING: no such image in this space.
EXEMPTION_RATIO_EXCEEDED: values are pieces and the total. EXEMPTION_REPEATED: values are the screens that have it.
try in a rejection lists parts to use instead.
