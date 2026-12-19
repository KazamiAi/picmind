export interface GalleryFilters {
  sort: 'latest' | 'popular' | 'discussed'
  period: 'all' | 'day' | 'week' | 'month'
  orientation: 'all' | 'landscape' | 'portrait' | 'square'
  explanation: 'all' | 'with' | 'without'
  rating: 'all' | 'general' | 'restricted'
}

export function defaultGalleryFilters(): GalleryFilters {
  return { sort: 'latest', period: 'all', orientation: 'all', explanation: 'all', rating: 'all' }
}
