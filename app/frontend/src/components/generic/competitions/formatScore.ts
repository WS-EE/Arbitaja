// Points can be fractional; show at most two decimals and never floating-point tails.
export const formatScore = (score?: number | null) =>
    (score ?? 0).toLocaleString(undefined, { maximumFractionDigits: 2 })
