import { computed, ref, watch, type Ref } from 'vue'

/**
 * Pages a list already in the browser (spec 0014), with the same shape as usePagedList's paging, so it plugs
 * into PaginationControls. The page goes back to the first when the list or the page size changes so much
 * that the current page would be empty.
 */
export function useClientPaging<T>(items: Ref<T[]>, initialSize = 20) {
    const page = ref(0)
    const pageSize = ref(initialSize)
    const totalElements = computed(() => items.value.length)
    const totalPages = computed(() => Math.max(1, Math.ceil(totalElements.value / pageSize.value)))
    const pageItems = computed(() => items.value.slice(page.value * pageSize.value, (page.value + 1) * pageSize.value))
    const goToPage = (p: number) => { page.value = Math.min(Math.max(0, p), totalPages.value - 1) }
    watch([totalPages, pageSize], () => { if (page.value > totalPages.value - 1) page.value = 0 })
    return { page, pageSize, totalElements, totalPages, pageItems, goToPage }
}
