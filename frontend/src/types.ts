export interface User {
  id: number
  email: string
  nickname: string
  avatar: string
  admin: boolean
}

export interface ImageInfo {
  id: number
  publicationId?: string | null
  publicationIndex?: number
  publicationSize?: number
  userId: number
  nickname: string
  userAvatar: string
  title: string
  userDescription: string
  publishRequested: boolean
  generateAiDescription: boolean
  restrictedSubmission: boolean
  aiPreviewAdopted: boolean
  aiGuidance: string
  aiProvider: string
  url: string
  width: number
  height: number
  aiTags: string[]
  aiDescription: string
  contentRating: 'GENERAL' | 'RESTRICTED'
  status: 0 | 1 | 2 | 3 | 4
  failureReason: string
  reviewFeedback: ReviewFeedback | null
  reviewSource: 'AI' | 'MANUAL'
  manualReviewReason: string
  likeCount: number
  commentCount: number
  liked: boolean
  createTime: string
}

export interface ImageComposeInput {
  title: string
  description: string
  generateAiDescription: boolean
  restrictedSubmission: boolean
  aiGuidance: string
  aiPreviewToken?: string
  discardAiPreview?: boolean
}

export interface BatchUploadResult {
  publicationId: string
  images: ImageInfo[]
}

export interface AiExplanationPreview {
  token: string
  safe: boolean
  contentRating: 'GENERAL' | 'RESTRICTED'
  reviewRequired: boolean
  aiDescription: string
  aiTags: string[]
  aiProvider: string
  reason: string
  reviewFeedback?: ReviewFeedback | null
  expiresAt: string | null
}

export interface ReviewIssue {
  target: string
  category: string
  reason: string
  location: string
  suggestion: string
}

export interface ReviewFeedback {
  source: 'ai' | 'provider' | 'local' | 'legacy' | 'manual'
  detailsAvailable: boolean
  summary: string
  issues: ReviewIssue[]
}

export interface Page<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface Comment {
  id: number
  imageId: number
  userId: number
  nickname: string
  avatar: string
  content: string
  createTime: string
}

export const statusLabels = ['识别中', '已完成', '审核未通过', '识别失败', '待复核'] as const
