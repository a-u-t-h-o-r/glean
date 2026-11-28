import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { CropBox } from '@/api/pages'

export const MAX_UPLOAD_BYTES = 10 * 1024 * 1024
export const LONG_EDGE_LIMIT = 2000

export const ACCEPT_IMAGE = 'image/png,image/jpeg,image/webp'

export interface PreparedImage {
  blob: Blob
  filename: string
  width: number
  height: number
  /** 原图长边是否超过 2000px 被缩过 */
  resized: boolean
}

function isBitmap(value: ImageBitmap | HTMLImageElement): value is ImageBitmap {
  return typeof ImageBitmap !== 'undefined' && value instanceof ImageBitmap
}

async function loadBitmap(file: File): Promise<ImageBitmap | HTMLImageElement> {
  if (typeof createImageBitmap === 'function') {
    try {
      // imageOrientation: 'from-image' 让手机竖拍照片的 EXIF 方向生效（frontend-guide §10）
      return await createImageBitmap(file, { imageOrientation: 'from-image' } as ImageBitmapOptions)
    } catch {
      /* 落到 <img> 回退 */
    }
  }
  const url = URL.createObjectURL(file)
  try {
    const img = new Image()
    await new Promise<void>((resolve, reject) => {
      img.onload = () => resolve()
      img.onerror = () => reject(new Error(COPY.image.decodeFailed))
      img.src = url
    })
    return img
  } finally {
    URL.revokeObjectURL(url)
  }
}

function toBlob(canvas: HTMLCanvasElement, quality: number): Promise<Blob> {
  return new Promise<Blob>((resolve, reject) => {
    canvas.toBlob(
      (blob) => (blob ? resolve(blob) : reject(new Error(COPY.image.encodeFailed))),
      'image/jpeg',
      quality,
    )
  })
}

/**
 * 客户端压缩四段进度中的第一段（0–40%，真实百分比，frontend-guide §5.1）：
 * 长边 2000px、JPEG 0.85、超 10MB 再退到 0.7，仍超则按 GLEAN-2002 处理。
 */
export async function prepareImage(
  file: File,
  onProgress?: (ratio: number) => void,
): Promise<PreparedImage> {
  onProgress?.(0.1)
  const source = await loadBitmap(file)
  const width = 'naturalWidth' in source ? source.naturalWidth : source.width
  const height = 'naturalHeight' in source ? source.naturalHeight : source.height
  onProgress?.(0.4)

  const scale = Math.min(1, LONG_EDGE_LIMIT / Math.max(width, height))
  const targetWidth = Math.max(1, Math.round(width * scale))
  const targetHeight = Math.max(1, Math.round(height * scale))

  const canvas = document.createElement('canvas')
  canvas.width = targetWidth
  canvas.height = targetHeight
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new ApiError('GLEAN-9002', COPY.image.canvasUnsupported, null, '', 500)
  ctx.fillStyle = '#ffffff'
  ctx.fillRect(0, 0, targetWidth, targetHeight)
  ctx.drawImage(source as CanvasImageSource, 0, 0, targetWidth, targetHeight)
  if (isBitmap(source)) source.close()
  onProgress?.(0.7)

  let blob = await toBlob(canvas, 0.85)
  if (blob.size > MAX_UPLOAD_BYTES) blob = await toBlob(canvas, 0.7)
  onProgress?.(1)

  if (blob.size > MAX_UPLOAD_BYTES) {
    throw new ApiError('GLEAN-2002', COPY.image.tooLarge, null, '', 413)
  }

  const base = file.name.replace(/\.[^.]+$/, '') || 'capture'
  return { blob, filename: `${base}.jpg`, width: targetWidth, height: targetHeight, resized: scale < 1 }
}

/** 从剪贴板事件里取第一张图片（粘贴入口，Ctrl+V / 右键粘贴都走这个） */
export function pickClipboardImage(event: ClipboardEvent): File | null {
  const items = event.clipboardData?.items
  if (!items) return null
  for (let index = 0; index < items.length; index += 1) {
    const item = items[index]
    if (item.kind === 'file' && item.type.startsWith('image/')) {
      return item.getAsFile()
    }
  }
  return null
}

/** 把区域框归一化到 0–1，并保证 w/h 为正（api-spec §5.2 crop 的 box 口径） */
export function normalizeBox(box: CropBox): CropBox {
  const clamp = (value: number): number => Math.min(1, Math.max(0, value))
  const left = clamp(Math.min(box.x, box.x + box.w))
  const top = clamp(Math.min(box.y, box.y + box.h))
  const right = clamp(Math.max(box.x, box.x + box.w))
  const bottom = clamp(Math.max(box.y, box.y + box.h))
  return { x: left, y: top, w: right - left, h: bottom - top }
}

/** 太小的框视为误触（小于 1% 宽高） */
export const isUsableBox = (box: CropBox): boolean => box.w > 0.01 && box.h > 0.01
