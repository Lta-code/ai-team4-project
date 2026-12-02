"""Trích xuất điều kiện truy vấn từ một tin nhắn tiếng Việt.

Trường chưa có giá trị hoặc có nhiều lựa chọn trả về None (null trong JSON).
Giá tính theo đồng Việt Nam nguyên, với hai cận bao gồm.
"""

import re
import unicodedata
from decimal import Decimal
from typing import TypedDict


class ChatbotFilters(TypedDict):
    size: str | None
    height_cm: float | None
    weight_kg: float | None
    price_min: int | None
    price_max: int | None
    order_code: str | None


_SIZE = r"(?:[2-6]xl|x{0,3}s|m|x{0,5}l|free\s*size|one\s*size)"
_SIZE_RE = re.compile(
    rf"\b(?:size|sz|kich\s+co|co|mac)\b\s*[:=]?\s*(?P<size>{_SIZE})\b"
    rf"(?P<alternative>\s*(?:/|,|hay\b|hoac\b|va\b)\s*(?:size\s+)?{_SIZE}\b)?"
)
_SIZE_ONLY_RE = re.compile(_SIZE)

_NUMBER = r"[0-9]{1,12}(?:[.,][0-9]{1,6})?"
_HEIGHT_RE = re.compile(
    rf"(?<![\w.,-])(?:(?P<label>\b(?:chieu\s+cao|cao))\s*[:=]?\s*)?"
    rf"(?:(?P<compact>[12])\s*m\s*(?P<remainder>[0-9]{{1,2}})"
    rf"|(?P<value>{_NUMBER})\s*(?P<unit>cm|m)\b"
    rf"|(?P<bare>{_NUMBER})(?!\s*(?:cm|m|kg|ky|can)\b))"
    r"(?!\w|[.,][0-9])"
)
_DIMENSION_RE = re.compile(r"\b(?:dai|rong|ngang|vong)\s*[:=]?\s*$")
_WEIGHT_RE = re.compile(
    rf"(?<![\w.,-])(?:(?:can\s+nang|nang)\s*[:=]?\s*(?P<bare>{_NUMBER})"
    rf"\s*(?:kg|ky|can)?|(?P<value>{_NUMBER})\s*(?:kg|ky|can))"
    r"(?!\w|[.,][0-9]|\s*(?:cm|m|g|gam|gram|lb|lbs|ta|tan)\b)"
)

_UNIT_MULTIPLIERS = {
    "vnd": 1, "d": 1, "₫": 1, "dong": 1,
    "k": 1000, "nghin": 1000, "ngan": 1000,
    "tr": 1_000_000, "trieu": 1_000_000,
}
_MONEY_UNIT = r"(?:trieu|tr|nghin|ngan|k|vnd|dong|d|₫)"
_MONEY_NUMBER = r"[0-9]{1,12}(?:[.,][0-9]{1,6}){0,4}"
_AMOUNT = rf"{_MONEY_NUMBER}(?:\s*{_MONEY_UNIT})?(?!\w|[.,][0-9]|\s*(?:cm|m|kg|ky|can)\b)"
_AMOUNT_RE = re.compile(rf"(?P<number>{_MONEY_NUMBER})(?:\s*(?P<unit>{_MONEY_UNIT}))?")
_GROUPED_NUMBER_RE = re.compile(r"[0-9]{1,3}(?P<separator>[.,])[0-9]{3}(?:(?P=separator)[0-9]{3})*")
_PRICE_RANGE_RE = re.compile(
    rf"(?<![\w.,-])(?:tu\s+)?(?P<low>{_AMOUNT})\s*(?:\bden\b|\btoi\b|[-–—])\s*(?P<high>{_AMOUNT})"
)
_PRICE_OPERATOR = {
    "duoi": (None, -1), "nho hon": (None, -1), "it hon": (None, -1),
    "toi da": (None, 0), "khong qua": (None, 0), "khong tren": (None, 0),
    "khong hon": (None, 0), "ngan sach": (None, 0),
    "tro xuong": (None, 0),
    "tren": (1, None), "hon": (1, None), "lon hon": (1, None),
    "tu": (0, None), "toi thieu": (0, None), "khong duoi": (0, None), "tro len": (0, None),
    "gia": (0, 0),
}
_PRICE_PREFIX_RE = re.compile(
    rf"\b(?P<operator>khong\s+(?:qua|tren|hon|duoi)|nho\s+hon|it\s+hon|lon\s+hon|"
    rf"toi\s+(?:da|thieu)|ngan\s+sach|duoi|tren|hon|tu|gia)"
    rf"\s*[:=]?\s*(?P<amount>{_AMOUNT})"
)
_PRICE_SUFFIX_RE = re.compile(
    rf"(?<![\w.,-])(?P<amount>{_AMOUNT})\s+(?P<operator>tro\s+(?:xuong|len))\b"
)
_BUDGET_RE = re.compile(
    rf"\b(?:toi|minh|em|anh|chi|to|tui)\s+(?:chi\s+)?co\s+"
    rf"(?P<amount>{_AMOUNT})(?!\s*(?:diem|voucher)\b)"
)

_ORDER_CODE = r"[A-Za-z0-9Đđ](?:[A-Za-z0-9Đđ_-]{1,30})[A-Za-z0-9Đđ]"
_ORDER_RE = re.compile(
    rf"\b(?:m[aã]\s+)?[dđ][oơ]n\b(?:\s+h[aà]ng\b)?"
    rf"\s*(?:l[aà]\s+)?[:=]?\s*#?\s*(?P<code>{_ORDER_CODE})(?![\w-])",
    re.IGNORECASE,
)
_ORDER_ONLY_RE = re.compile(r"#?(?P<code>(?:[dđ]h|ord)[-_]?[0-9][A-Za-z0-9_-]{0,27})", re.IGNORECASE)


def _money_unit(amount: str) -> str | None:
    return _AMOUNT_RE.fullmatch(amount)["unit"]


def _vnd(amount: str, inherited_unit: str | None = None) -> int | None:
    """Đổi một số tiền sang VND, hoặc trả None nếu đơn vị mơ hồ."""
    match = _AMOUNT_RE.fullmatch(amount)
    number, unit = match["number"], match["unit"]
    if unit is None and inherited_unit and re.fullmatch(r"[0-9]{1,3}", number):
        unit = inherited_unit

    multiplier = _UNIT_MULTIPLIERS.get(unit, 1)
    if multiplier == 1 and _GROUPED_NUMBER_RE.fullmatch(number):
        number = number.replace(".", "").replace(",", "")
    if number.count(".") + number.count(",") > 1:
        return None
    if multiplier == 1 and not number.isdecimal():
        return None
    value = Decimal(number.replace(",", ".")) * multiplier
    if value != value.to_integral_value() or value < (1000 if unit is None else 1):
        return None
    return int(value)


def _prices(text: str) -> tuple[int | None, int | None]:
    lower_bounds = []
    upper_bounds = []
    ranges = []

    for match in _PRICE_RANGE_RE.finditer(text):
        first, second = match["low"], match["high"]
        low = _vnd(first, _money_unit(second))
        high = _vnd(second, _money_unit(first))
        if low is not None and high is not None:
            ranges.append(match.span())
            lower_bounds.append(low)
            upper_bounds.append(high)

    for pattern in (_PRICE_PREFIX_RE, _PRICE_SUFFIX_RE,_BUDGET_RE):
        for match in pattern.finditer(text):
            if any(start < match.end() and match.start() < end for start, end in ranges):
                continue
            amount = _vnd(match["amount"])
            if amount is None:
                continue
            operator = (
            "ngan sach"
            if pattern is _BUDGET_RE
            else " ".join(match["operator"].split())
            )
            minimum_delta, maximum_delta = _PRICE_OPERATOR[operator]
            if minimum_delta is not None:
                lower_bounds.append(amount + minimum_delta)
            if maximum_delta is not None:
                upper_bounds.append(amount + maximum_delta)

    minimum = max(lower_bounds, default=None)
    maximum = min(upper_bounds, default=None)
    if minimum is not None and maximum is not None and minimum > maximum:
        return None, None
    return minimum, maximum


def extract_filters(message: str) -> ChatbotFilters:
    """Nhận tin nhắn gốc và trả về phần filters của JSON gửi Backend."""
    original = unicodedata.normalize("NFKC", message).strip()
    text = "".join(
        char for char in unicodedata.normalize("NFD", original.lower().replace("đ", "d"))
        if not unicodedata.combining(char)
    )

    size_matches = list(_SIZE_RE.finditer(text))
    sizes = {re.sub(r"\s+", "", match["size"]).upper() for match in size_matches}
    if any(match["alternative"] for match in size_matches):
        sizes.clear()
    if _SIZE_ONLY_RE.fullmatch(text):
        sizes.add(re.sub(r"\s+", "", text).upper())

    heights = set()
    for match in _HEIGHT_RE.finditer(text):
        if match["label"] is None and (
            match["bare"] is not None or _DIMENSION_RE.search(text[:match.start()])
        ):
            continue
        if match["compact"] is not None:
            height = int(match["compact"]) * 100 + int(match["remainder"].ljust(2, "0"))
        else:
            height = float((match["value"] or match["bare"]).replace(",", "."))
            if match["unit"] == "m" or (match["unit"] is None and 0 < height < 3):
                height *= 100
        if 45 <= height <= 250:
            heights.add(round(height, 2))

    weights = set()
    for match in _WEIGHT_RE.finditer(text):
        weight = float((match["bare"] or match["value"]).replace(",", "."))
        if 2 <= weight <= 500:
            weights.add(weight)

    order_matches = list(_ORDER_RE.finditer(original))
    standalone_order = _ORDER_ONLY_RE.fullmatch(original)
    if standalone_order is not None:
        order_matches.append(standalone_order)
    order_codes = {
        match["code"] for match in order_matches if any(c.isdigit() for c in match["code"])
    }

    price_min, price_max = _prices(text)
    return {
        "size": next(iter(sizes)) if len(sizes) == 1 else None,
        "height_cm": next(iter(heights)) if len(heights) == 1 else None,
        "weight_kg": next(iter(weights)) if len(weights) == 1 else None,
        "price_min": price_min,
        "price_max": price_max,
        "order_code": next(iter(order_codes)) if len(order_codes) == 1 else None,
    }
