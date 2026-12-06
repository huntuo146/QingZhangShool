"""独立短生命周期 OCR 子进程：python -m app.services.ocr_worker <image_path> <mode>。"""

from __future__ import annotations

import contextlib
import json
import os
import sys

# 2C2G 低内存保护：必须在导入 RapidOCR / onnxruntime 之前设置线程数。
os.environ.setdefault("OMP_NUM_THREADS", "1")
os.environ.setdefault("OPENBLAS_NUM_THREADS", "1")
os.environ.setdefault("MKL_NUM_THREADS", "1")

import cv2
import numpy as np

_VALID_MODES = {"auto", "receipt", "takeout"}


@contextlib.contextmanager
def _redirect_stdout_to_stderr():
    """把文件描述符 1 临时指向 stderr，保证 stdout 只有最终 JSON。"""
    try:
        sys.stdout.flush()
        saved_fd = os.dup(1)
        os.dup2(2, 1)
    except OSError:
        yield
        return
    try:
        yield
    finally:
        try:
            sys.stdout.flush()
            os.dup2(saved_fd, 1)
        finally:
            os.close(saved_fd)


def _load_image(image_path: str) -> np.ndarray:
    """用 imdecode + fromfile 读取图片，兼容 Windows 中文路径。"""
    data = np.fromfile(image_path, dtype=np.uint8)
    image = cv2.imdecode(data, cv2.IMREAD_COLOR)
    if image is None:
        raise ValueError("无法读取图片文件")
    return image


def _order_points(points: np.ndarray) -> np.ndarray:
    ordered = np.zeros((4, 2), dtype="float32")
    sums = points.sum(axis=1)
    ordered[0] = points[np.argmin(sums)]
    ordered[2] = points[np.argmax(sums)]
    diffs = np.diff(points, axis=1)
    ordered[1] = points[np.argmin(diffs)]
    ordered[3] = points[np.argmax(diffs)]
    return ordered


def _four_point_transform(image: np.ndarray, points: np.ndarray) -> np.ndarray:
    rect = _order_points(points)
    top_left, top_right, bottom_right, bottom_left = rect
    width = int(
        max(
            np.linalg.norm(bottom_right - bottom_left),
            np.linalg.norm(top_right - top_left),
        )
    )
    height = int(
        max(
            np.linalg.norm(top_right - bottom_right),
            np.linalg.norm(top_left - bottom_left),
        )
    )
    if width <= 0 or height <= 0:
        return image
    destination = np.array(
        [[0, 0], [width - 1, 0], [width - 1, height - 1], [0, height - 1]],
        dtype="float32",
    )
    matrix = cv2.getPerspectiveTransform(rect, destination)
    return cv2.warpPerspective(image, matrix, (width, height))


def _warp_receipt_if_confident(image: np.ndarray) -> np.ndarray:
    """仅在检测到面积 >= 25% 的四边形轮廓时做透视矫正，否则原图回退。"""
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    blurred = cv2.GaussianBlur(gray, (5, 5), 0)
    edges = cv2.Canny(blurred, 50, 150)
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    image_area = float(image.shape[0] * image.shape[1])
    if image_area <= 0:
        return image
    for contour in sorted(contours, key=cv2.contourArea, reverse=True)[:10]:
        area = float(cv2.contourArea(contour))
        if area < image_area * 0.25:
            continue
        perimeter = cv2.arcLength(contour, True)
        approx = cv2.approxPolyDP(contour, 0.02 * perimeter, True)
        if len(approx) == 4 and cv2.isContourConvex(approx):
            return _four_point_transform(image, approx.reshape(4, 2).astype("float32"))
    return image


def _enhance_receipt(image: np.ndarray) -> np.ndarray:
    """热敏小票轻量 CLAHE 局部对比度增强。"""
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    clahe = cv2.createCLAHE(clipLimit=2.0, tileGridSize=(8, 8))
    enhanced = clahe.apply(gray)
    return cv2.cvtColor(enhanced, cv2.COLOR_GRAY2BGR)


def _prepare_image(image: np.ndarray, mode: str) -> np.ndarray:
    height, width = image.shape[:2]
    if mode == "takeout" or (mode == "auto" and height / max(width, 1) >= 1.65):
        return image
    warped = _warp_receipt_if_confident(image)
    return _enhance_receipt(warped)


def _run_ocr(image: np.ndarray) -> dict[str, object]:
    from rapidocr_onnxruntime import RapidOCR

    try:
        engine = RapidOCR(intra_op_num_threads=1, inter_op_num_threads=1)
    except TypeError:
        engine = RapidOCR()

    output = engine(image)
    result = output[0] if isinstance(output, tuple) else output

    boxes: list[dict[str, object]] = []
    if result:
        for item in result:
            try:
                raw_box, text, score = item[0], item[1], item[2]
            except (TypeError, IndexError):
                continue
            points = np.asarray(raw_box, dtype=float).reshape(-1, 2)
            if points.shape[0] < 1:
                continue
            boxes.append(
                {
                    "text": str(text),
                    "box": [[float(point[0]), float(point[1])] for point in points],
                    "score": float(score) if score is not None else 0.0,
                }
            )

    height, width = image.shape[:2]
    return {"width": int(width), "height": int(height), "boxes": boxes}


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(
            "usage: python -m app.services.ocr_worker <image_path> <mode>",
            file=sys.stderr,
        )
        return 2

    image_path, mode = argv[1], argv[2]
    if mode not in _VALID_MODES:
        print(f"invalid mode: {mode}", file=sys.stderr)
        return 2

    try:
        image = _load_image(image_path)
        prepared = _prepare_image(image, mode)
        with _redirect_stdout_to_stderr():
            payload = _run_ocr(prepared)
    except Exception as exc:
        print(f"OCR worker error: {exc}", file=sys.stderr)
        return 1

    encoded = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    buffer = getattr(sys.stdout, "buffer", None)
    if buffer is not None:
        buffer.write(encoded + b"\n")
        buffer.flush()
    else:
        sys.stdout.write(encoded.decode("utf-8") + "\n")
        sys.stdout.flush()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
