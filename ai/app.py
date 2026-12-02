"""API nhận tin nhắn từ Backend và trả kết quả PhoBERT."""

import logging
from contextlib import asynccontextmanager
from time import perf_counter

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from predict import predict


logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    started = perf_counter()
    predict("Xin chào shop")  # Load checkpoint and warm the first real forward pass before accepting requests.
    logger.info("PhoBERT load + warmup completed in %.0f ms", (perf_counter() - started) * 1000)
    yield


app = FastAPI(title="PhoBERT Chatbot AI Service", lifespan=lifespan)


class AnalyzeRequest(BaseModel):
    text: str = Field(min_length=1, max_length=4000)


@app.post("/v1/analyze")
def analyze(request: AnalyzeRequest) -> dict[str, object]:
    if not request.text.strip():
        raise HTTPException(status_code=422, detail="Tin nhắn phải có nội dung.")

    try:
        return predict(request.text)
    except FileNotFoundError as error:
        logger.exception("Không tìm thấy file mô hình PhoBERT.")
        raise HTTPException(
            status_code=503, detail="AI Service chưa có file mô hình cần thiết."
        ) from error
