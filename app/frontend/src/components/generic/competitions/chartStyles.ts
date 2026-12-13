// Line styles for the score chart (spec 0028): every competitor in a competition of up to 20 gets
// a colour no one else has, and the marker shape and dash style add a second cue for viewers who
// can't tell the colours apart, or for more than 20 competitors.

// 20 colours, each at least 3:1 against the white background and at least ΔE 17 from each other,
// ordered so that the first ones are the most distinct.
export const CHART_COLOURS = [
    '#1f5fbf', '#e65100', '#2e7d32', '#ff1493', '#5d4037',
    '#9e7700', '#00838f', '#8e24aa', '#800000', '#000080',
    '#039be5', '#ad1457', '#a0522d', '#2f4f4f', '#c62828',
    '#808000', '#283593', '#00695c', '#5e35b1', '#0099c6',
] as const

const SYMBOLS = ['circle', 'rect', 'triangle', 'diamond', 'roundRect'] as const
const LINE_TYPES = ['solid', 'dashed', 'dotted'] as const

export type SeriesStyle = {
    color: string
    symbol: (typeof SYMBOLS)[number]
    lineType: (typeof LINE_TYPES)[number]
}

/**
 * The style of each competitor, keyed by competitor id.
 *
 * Styles follow the competitors' order by id, not the order of the results, so a competitor keeps
 * their colour when the results re-sort on a refresh. A competitor added later normally has a
 * higher id and leaves the others' colours alone. Colour, marker and dash style together are
 * unique for up to 60 competitors.
 */
export function seriesStyles(competitorIds: number[]): Map<number, SeriesStyle> {
    const ids = [...new Set(competitorIds)].sort((a, b) => a - b)
    return new Map(ids.map((id, rank) => [id, {
        color: CHART_COLOURS[rank % CHART_COLOURS.length],
        symbol: SYMBOLS[rank % SYMBOLS.length],
        lineType: LINE_TYPES[Math.floor(rank / 10) % LINE_TYPES.length],
    }]))
}
