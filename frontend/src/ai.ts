import type { ImageInfo } from './types'

const aiProviderLabels = new Map([
  ['openai', 'OpenAI 兼容模型'],
  ['qwen', '百炼 Qwen-VL'],
  ['zhipu', '智谱 GLM']
])

export function getAiProviderLabel(provider: string): string {
  return aiProviderLabels.get(provider) ?? 'AI 模型'
}
export function hasAiExplanation(image: Pick<ImageInfo, 'generateAiDescription' | 'aiDescription'> | null | undefined): boolean {
  return image?.generateAiDescription === true && Boolean(image.aiDescription?.trim())
}
