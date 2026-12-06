import { watch, onUnmounted, Ref } from 'vue'

/**
 * Calls `callback` every `interval` ms while `enabled` is true.
 *
 * Starts immediately when `enabled` is already true, restarts when the interval changes,
 * and stops when the component unmounts.
 */
export function useAutoRefresh(callback: () => void, interval: Ref<number>, enabled: Ref<boolean>) {
    let handle: ReturnType<typeof setInterval> | null = null

    function start() {
        stop()
        handle = setInterval(callback, interval.value)
    }

    function stop() {
        if (handle !== null) {
            clearInterval(handle)
            handle = null
        }
    }

    watch(enabled, (active) => {
        if (active) start()
        else stop()
    }, { immediate: true })

    watch(interval, () => {
        if (enabled.value) start()
    })

    onUnmounted(stop)

    return { start, stop }
}
