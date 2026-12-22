"""本地读取发票。stdin 原件字节，stdout 仅输出类型与识别文本，不联网。"""
import ctypes as ct
import io, json, os, sys
from pathlib import Path
from PIL import Image, ImageOps
Image.MAX_IMAGE_PIXELS = 24000000

def ocr(image):
    # root 本机 OCR 目录。直接调用 Tesseract 库，避免依赖独立命令的 DLL 搜索顺序。
    root = Path(os.getenv("TESSERACT_HOME", r"E:\tessseract-ocr"))
    with os.add_dll_directory(str(root)):
        lib = ct.CDLL(str(root / "libtesseract-5.dll"))
        lib.TessBaseAPICreate.restype = ct.c_void_p
        lib.TessBaseAPIGetUTF8Text.restype = ct.c_void_p
        handle = ct.c_void_p(lib.TessBaseAPICreate())
        if not handle:
            return ""
        try:
            if lib.TessBaseAPIInit3(handle, os.fsencode(root / "tessdata"), b"chi_sim+eng"):
                return ""
            gray = ImageOps.grayscale(ImageOps.exif_transpose(image))
            gray.thumbnail((2300,2300))
            pixels = gray.tobytes()
            lib.TessBaseAPISetImage(handle, pixels, gray.width, gray.height, 1, gray.width)
            lib.TessBaseAPISetPageSegMode(handle, 6)
            ptr = ct.c_void_p(lib.TessBaseAPIGetUTF8Text(handle))
            if not ptr: return ""
            try: return ct.string_at(ptr).decode("utf8", "replace")
            finally: lib.TessDeleteText(ptr)
        finally:
            lib.TessBaseAPIDelete(handle)

def recognize(image):
    try: return ocr(image).strip()
    except Exception: return ""

def read(raw):
    # raw 上传字节，pages 分页文字。PDF 最多五页，优先提取文本层。
    if raw.startswith(b"%PDF-"):
        import pypdfium2 as pdf
        if b"%%EOF" not in raw[-2048:]: raise ValueError()
        doc = pdf.PdfDocument(raw)
        if not 1 <= len(doc) <= 5: raise ValueError()
        pages = []
        for page in doc:
            text = page.get_textpage().get_text_range().strip()
            if len(text) < 24:
                longest = max(page.get_size())
                if longest <= 0: raise ValueError()
                text = recognize(page.render(scale=min(3,2000/longest)).to_pil()) or text
            pages.append(text or "本页未识别，请人工核对")
        return "application/pdf", "\n".join(pages)
    image = Image.open(io.BytesIO(raw))
    if image.format not in ("JPEG","PNG") or image.width*image.height>24000000: raise ValueError()
    image.load()
    return Image.MIME[image.format], recognize(image)

try:
    mime, text = read(sys.stdin.buffer.read())
    print(json.dumps(dict(mime=mime,text=text.replace("\x00","")[:6000])))
except Exception:
    print(json.dumps(dict(error=True)))
