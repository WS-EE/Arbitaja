const HTML_ESCAPES: Record<string, string> = {
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
}

/**
 * Escapes text for safe use inside an HTML string. Use it whenever data ends up in
 * HTML that Vue does not escape for you, e.g. ECharts tooltip formatters.
 */
export function escapeHtml(value: unknown): string {
    return String(value ?? '').replace(/[&<>"']/g, (ch) => HTML_ESCAPES[ch])
}
