<script setup lang="ts">
/**
 * The one table format of the app: a Bootstrap table with a light header row, hover and middle-aligned cells,
 * scrolling sideways on narrow screens. Callers give <thead> (with SortHeader cells where sortable) and <tbody>;
 * put PaginationControls under it for long lists. `small` is for tables inside tabs and cards.
 */
defineProps<{ small?: boolean; bordered?: boolean }>()
</script>

<template>
    <div class="table-responsive">
        <table class="table table-hover align-middle data-table" :class="{ 'table-sm': small, 'table-bordered': bordered }">
            <slot />
        </table>
    </div>
</template>

<style scoped>
.data-table :deep(thead th) {
    background-color: var(--bs-tertiary-bg);
    white-space: nowrap;
}
</style>
