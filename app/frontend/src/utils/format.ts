import { DateTime } from 'luxon'

// One set of formats for every page (spec 0033). Times are shown in the viewer's time zone. A value with an
// offset keeps its moment; one without is read as UTC, which is what the backend stores.

const NONE = '—'

const parse = (iso?: string | null): DateTime | null => {
    if (!iso) return null
    const time = DateTime.fromISO(iso, { zone: 'utc' }).toLocal()
    return time.isValid ? time : null
}

const format = (iso: string | null | undefined, pattern: string) => parse(iso)?.toFormat(pattern) ?? NONE

/** Competition times, key expiry, agents' last poll, deleted and purge dates, signups. */
export const formatDateTime = (iso?: string | null) => format(iso, 'dd/MM/yyyy HH:mm')

/** Score history, score changes and check runs, where the order within a minute matters. */
export const formatDateTimeSeconds = (iso?: string | null) => format(iso, 'dd/MM/yyyy HH:mm:ss')

/** The archived badge, role assignment dates, a key's last use. */
export const formatDate = (iso?: string | null) => format(iso, 'dd/MM/yyyy')

// Points can be fractional; show at most two decimals and never floating-point tails.
export const formatScore = (score?: number | null) =>
    (score ?? 0).toLocaleString(undefined, { maximumFractionDigits: 2 })
