/** All editing stays in the browser. Only the exported file is uploaded. */
export const MAX_SOURCE_BYTES = 50 * 1024 * 1024
const TARGET_BYTES = 4 * 1024 * 1024
const MAX_OUTPUT_BYTES = 10 * 1024 * 1024
const MAX_SOURCE_PIXELS = 100_000_000
const MAX_WORK_PIXELS = 48_000_000
const MAX_OUTPUT_PIXELS = 10_000_000
const MAX_WORK_EDGE = 8192
const MAX_SOURCE_EDGE = 20_000
const HEADER_BYTES = 2 * 1024 * 1024

export type ImageFormat = 'image/jpeg' | 'image/png'
export interface CropRect { x: number; y: number; width: number; height: number }
export interface EditableImage {
  source: CanvasImageSource
  width: number
  height: number
  fileName: string
  mimeType: ImageFormat
  close(): void
}
export interface EditedImage { file: File; width: number; height: number }
export interface ImageExportOptions {
  maxEdge?: number
  format: ImageFormat
  quality?: number
  fileName?: string
}

interface ImageMetadata { width: number; height: number; orientation: number; mimeType: ImageFormat }
const finite = (value: number) => Number.isFinite(value)
const clamp = (value: number, low: number, high: number) => Math.min(high, Math.max(low, value))

function assertDimensions(width: number, height: number) {
  if (!Number.isInteger(width) || !Number.isInteger(height) || width < 1 || height < 1 ||
    width > MAX_SOURCE_EDGE || height > MAX_SOURCE_EDGE || width * height > MAX_SOURCE_PIXELS) {
    throw new Error('图片分辨率过大或尺寸异常，请先将原图缩小到 1 亿像素、单边 20000 像素以内。')
  }
}

/** Read only the EXIF orientation; all offsets remain inside the containing segment. */
function exifOrientation(bytes: Uint8Array, start: number, end: number): number {
  if (end - start < 8) return 1
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const little = bytes[start] === 0x49 && bytes[start + 1] === 0x49
  if (!little && !(bytes[start] === 0x4d && bytes[start + 1] === 0x4d)) return 1
  if (view.getUint16(start + 2, little) !== 42) return 1
  const relative = view.getUint32(start + 4, little)
  const directory = start + relative
  if (relative < 8 || directory + 2 > end) return 1
  const count = view.getUint16(directory, little)
  for (let index = 0; index < count; index++) {
    const entry = directory + 2 + index * 12
    if (entry + 12 > end) return 1
    if (view.getUint16(entry, little) === 0x112 && view.getUint16(entry + 2, little) === 3 &&
      view.getUint32(entry + 4, little) === 1) {
      const orientation = view.getUint16(entry + 8, little)
      return orientation >= 1 && orientation <= 8 ? orientation : 1
    }
  }
  return 1
}

async function readMetadata(file: File): Promise<ImageMetadata> {
  if (!file.size) throw new Error('图片文件为空，请重新选择。')
  if (file.size > MAX_SOURCE_BYTES) throw new Error('原图超过 50 MB，请先在本地缩小后再选择。')
  let bytes: Uint8Array
  try { bytes = new Uint8Array(await file.slice(0, HEADER_BYTES).arrayBuffer()) }
  catch { throw new Error('无法读取图片文件，请重新选择。') }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let width = 0, height = 0, orientation = 1
  let mimeType: ImageFormat
  const png = [137, 80, 78, 71, 13, 10, 26, 10]
  if (bytes.length >= 24 && png.every((value, index) => bytes[index] === value) &&
    view.getUint32(8) === 13 && view.getUint32(12) === 0x49484452) {
    mimeType = 'image/png'
    width = view.getUint32(16)
    height = view.getUint32(20)
    for (let offset = 8; offset + 12 <= bytes.length;) {
      const length = view.getUint32(offset)
      const end = offset + 12 + length
      if (end > bytes.length) break
      if (view.getUint32(offset + 4) === 0x65584966) {
        orientation = exifOrientation(bytes, offset + 8, offset + 8 + length)
        break
      }
      offset = end
    }
  } else if (bytes.length >= 4 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    mimeType = 'image/jpeg'
    for (let offset = 2; offset < bytes.length;) {
      if (bytes[offset++] !== 0xff) throw new Error('JPEG 文件头不完整，请重新导出图片后再试。')
      while (offset < bytes.length && bytes[offset] === 0xff) offset++
      if (offset >= bytes.length) break
      const marker = bytes[offset++]!
      if (marker === 0xda || marker === 0xd9) break
      if (marker === 0x01 || marker >= 0xd0 && marker <= 0xd7) continue
      if (offset + 2 > bytes.length) break
      const length = view.getUint16(offset)
      if (length < 2) throw new Error('JPEG 文件头不完整，请重新导出图片后再试。')
      const end = offset + length
      if (end > bytes.length) break
      if ([0xc0, 0xc1, 0xc2, 0xc3, 0xc5, 0xc6, 0xc7, 0xc9, 0xca, 0xcb, 0xcd, 0xce, 0xcf].includes(marker)) {
        if (length < 8) throw new Error('JPEG 图片尺寸无效，请重新选择。')
        height = view.getUint16(offset + 3)
        width = view.getUint16(offset + 5)
      } else if (marker === 0xe1 && length >= 16 &&
        bytes[offset + 2] === 0x45 && bytes[offset + 3] === 0x78 && bytes[offset + 4] === 0x69 &&
        bytes[offset + 5] === 0x66 && bytes[offset + 6] === 0 && bytes[offset + 7] === 0) {
        orientation = exifOrientation(bytes, offset + 8, end)
      }
      offset = end
    }
    if (!width || !height) throw new Error('无法读取 JPEG 尺寸，请重新导出图片后再试。')
  } else {
    throw new Error('请选择真实的 JPEG 或 PNG 图片，修改文件后缀无法转换格式。')
  }
  assertDimensions(width, height)
  if (orientation >= 5) [width, height] = [height, width]
  return { width, height, orientation, mimeType }
}

function workingSize(width: number, height: number) {
  const scale = Math.min(1, MAX_WORK_EDGE / width, MAX_WORK_EDGE / height,
    Math.sqrt(MAX_WORK_PIXELS / (width * height)))
  return { width: Math.max(1, Math.floor(width * scale)), height: Math.max(1, Math.floor(height * scale)) }
}

function makeCanvas(width: number, height: number) {
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  const context = canvas.getContext('2d')
  if (!context) throw new Error('当前浏览器无法编辑图片，请换用较新的浏览器。')
  return { canvas, context }
}

function ownedImage(source: CanvasImageSource, width: number, height: number, file: File,
  mimeType: ImageFormat, release: () => void): EditableImage {
  let closed = false
  return { source, width, height, fileName: file.name, mimeType,
    close() { if (!closed) { closed = true; release() } },
  }
}

async function loadWithImage(file: File, metadata: ImageMetadata): Promise<EditableImage> {
  // Older decoders cannot resize while decoding. Bound their full-resolution allocation too.
  if (metadata.width * metadata.height > 64_000_000 || Math.max(metadata.width, metadata.height) > 16_384) {
    throw new Error('当前浏览器无法直接处理这张大图，请换用较新的浏览器或先缩小原图。')
  }
  const url = URL.createObjectURL(file)
  const image = new Image()
  try {
    await new Promise<void>((resolve, reject) => {
      const timer = setTimeout(() => { image.onload = null; image.onerror = null; reject(new Error('图片读取超时，请重新选择。')) }, 30_000)
      image.onload = () => { clearTimeout(timer); image.onload = null; image.onerror = null; resolve() }
      image.onerror = () => { clearTimeout(timer); image.onload = null; image.onerror = null; reject(new Error('图片无法解码，文件可能已损坏。')) }
      image.src = url
    })
    // HTMLImageElement and createImageBitmap(from-image) both respect EXIF orientation.
    assertDimensions(image.naturalWidth, image.naturalHeight)
    const size = workingSize(image.naturalWidth, image.naturalHeight)
    const { canvas, context } = makeCanvas(size.width, size.height)
    try { context.drawImage(image, 0, 0, size.width, size.height) }
    catch { canvas.width = 0; canvas.height = 0; throw new Error('图片无法读取，请重新选择。') }
    return ownedImage(canvas, size.width, size.height, file, metadata.mimeType,
      () => { canvas.width = 0; canvas.height = 0 })
  } finally {
    image.onload = null
    image.onerror = null
    image.src = ''
    URL.revokeObjectURL(url)
  }
}

export async function openEditableImage(file: File): Promise<EditableImage> {
  const metadata = await readMetadata(file)
  const size = workingSize(metadata.width, metadata.height)
  if (typeof createImageBitmap === 'function') {
    let bitmap: ImageBitmap | undefined
    try {
      bitmap = await createImageBitmap(file, { imageOrientation: 'from-image',
        resizeWidth: size.width, resizeHeight: size.height, resizeQuality: 'high' })
      assertDimensions(bitmap.width, bitmap.height)
      if (bitmap.width <= MAX_WORK_EDGE && bitmap.height <= MAX_WORK_EDGE &&
        bitmap.width * bitmap.height <= MAX_WORK_PIXELS) {
        const decoded = bitmap
        return ownedImage(decoded, decoded.width, decoded.height, file, metadata.mimeType, () => decoded.close())
      }
      // Some older implementations ignore the resize options.
      const resized = workingSize(bitmap.width, bitmap.height)
      const { canvas, context } = makeCanvas(resized.width, resized.height)
      try { context.drawImage(bitmap, 0, 0, resized.width, resized.height) }
      catch { canvas.width = 0; canvas.height = 0; throw new Error('图片无法读取，请重新选择。') }
      bitmap.close()
      bitmap = undefined
      return ownedImage(canvas, resized.width, resized.height, file, metadata.mimeType,
        () => { canvas.width = 0; canvas.height = 0 })
    } catch {
      bitmap?.close()
      // Safari versions without resize options can still use their native image decoder.
    }
  }
  return loadWithImage(file, metadata)
}

/** Crop coordinates and center are measured in pixels of the decoded working image. */
export function fitCrop(width: number, height: number, ratio: number | null,
  zoom: number, centerX: number, centerY: number): CropRect {
  if (![width, height, zoom, centerX, centerY].every(finite) || width < 1 || height < 1 ||
    ratio !== null && (!finite(ratio) || ratio <= 0)) throw new Error('裁剪参数无效，请重新选择裁剪区域。')
  const aspect = ratio ?? width / height
  const baseWidth = Math.min(width, height * aspect)
  const baseHeight = baseWidth / aspect
  if (baseWidth < 1 || baseHeight < 1) throw new Error('图片尺寸过小，无法使用这个裁剪比例。')
  const magnification = clamp(zoom, 1, Math.min(8, baseWidth, baseHeight))
  const cropWidth = baseWidth / magnification
  const cropHeight = baseHeight / magnification
  const x = clamp(centerX - cropWidth / 2, 0, width - cropWidth)
  const y = clamp(centerY - cropHeight / 2, 0, height - cropHeight)
  return { x, y, width: cropWidth, height: cropHeight }
}

function encode(canvas: HTMLCanvasElement, format: ImageFormat, quality: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    let finished = false
    const timer = setTimeout(() => { finished = true; reject(new Error('图片导出超时，请降低输出尺寸后重试。')) }, 30_000)
    const fail = () => { clearTimeout(timer); finished = true; reject(new Error('图片导出失败，请降低输出尺寸后重试。')) }
    try {
      canvas.toBlob(blob => {
        if (finished) return
        if (!blob || !blob.size || blob.type !== format) { fail(); return }
        clearTimeout(timer)
        finished = true
        resolve(blob)
      }, format, quality)
    } catch { fail() }
  })
}

export async function exportEditedImage(image: EditableImage, crop: CropRect,
  options: ImageExportOptions): Promise<EditedImage> {
  const maxEdge = options.maxEdge ?? 2560
  const quality = options.quality ?? 0.92
  const values = [image.width, image.height, crop.x, crop.y, crop.width, crop.height, maxEdge, quality]
  if (!values.every(finite) || image.width < 1 || image.height < 1 || crop.x < 0 || crop.y < 0 ||
    crop.width < 1 || crop.height < 1 || crop.x + crop.width > image.width + 0.000001 ||
    crop.y + crop.height > image.height + 0.000001 || maxEdge < 1 || maxEdge > 10_000 ||
    quality < 0.1 || quality > 1 || !['image/jpeg', 'image/png'].includes(options.format)) {
    throw new Error('裁剪或输出参数无效，请重新选择裁剪区域。')
  }
  const cropWidth = Math.min(crop.width, image.width - crop.x)
  const cropHeight = Math.min(crop.height, image.height - crop.y)
  const scale = Math.min(1, maxEdge / cropWidth, maxEdge / cropHeight,
    Math.sqrt(MAX_OUTPUT_PIXELS / (cropWidth * cropHeight)))
  let width = Math.max(1, Math.floor(cropWidth * scale))
  let height = Math.max(1, Math.floor(cropHeight * scale))
  const { canvas, context } = makeCanvas(width, height)
  try {
    // A bounded loop handles high-entropy PNG files without changing their transparency.
    for (let attempt = 0; attempt < 8; attempt++) {
      canvas.width = width
      canvas.height = height
      context.imageSmoothingEnabled = true
      context.imageSmoothingQuality = 'high'
      if (options.format === 'image/jpeg') {
        context.fillStyle = '#ffffff'
        context.fillRect(0, 0, width, height)
      }
      try { context.drawImage(image.source, crop.x, crop.y, cropWidth, cropHeight, 0, 0, width, height) }
      catch { throw new Error('无法绘制裁剪区域，请重新选择图片。') }
      const qualities = options.format === 'image/png' ? [quality] :
        [...new Set([quality, Math.min(quality, 0.8), Math.min(quality, 0.65), Math.min(quality, 0.5)])]
      let blob: Blob | undefined
      for (const value of qualities) {
        blob = await encode(canvas, options.format, value)
        if (blob.size <= TARGET_BYTES && blob.size < MAX_OUTPUT_BYTES) {
          const stem = (options.fileName ?? image.fileName).replace(/\.[^.]*$/, '').slice(0, 120).trim() || '图片'
          const extension = options.format === 'image/png' ? '.png' : '.jpg'
          return { file: new File([blob], `${stem}${extension}`, { type: options.format, lastModified: Date.now() }), width, height }
        }
      }
      if (!blob) break
      const reduction = clamp(Math.sqrt(TARGET_BYTES / blob.size) * 0.92, 0.25, 0.85)
      const nextWidth = Math.max(1, Math.floor(width * reduction))
      const nextHeight = Math.max(1, Math.floor(height * reduction))
      if (nextWidth === width && nextHeight === height) break
      width = nextWidth
      height = nextHeight
    }
    throw new Error('图片压缩后仍然过大，请缩小裁剪范围或选择更低的输出尺寸。')
  } finally {
    canvas.width = 0
    canvas.height = 0
  }
}

export function formatFileSize(bytes: number): string {
  if (!finite(bytes) || bytes < 0) return '未知大小'
  return bytes >= 1024 * 1024 ? `${(bytes / (1024 * 1024)).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`
}
