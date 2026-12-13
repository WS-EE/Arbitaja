<script setup lang="ts">
import { computed } from 'vue'

/** A sortable column header for DataTable: click to sort by `field`, again to reverse. */
const props = defineProps<{ field: string; sortField: string; sortDir: 'asc' | 'desc' | string }>()
const emit = defineEmits<{ sort: [field: string] }>()
const active = computed(() => props.sortField === props.field)
</script>

<template>
    <th scope="col" role="button" class="user-select-none"
        :aria-sort="active ? (sortDir === 'asc' ? 'ascending' : 'descending') : 'none'" @click="emit('sort', field)">
        <slot />
        <span v-if="active" class="ms-1">{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
    </th>
</template>
