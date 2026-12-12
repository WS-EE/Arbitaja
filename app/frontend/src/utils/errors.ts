/** Text of a caught value: `Error.message` for errors, otherwise the value itself. */
export const errorMessage = (error: unknown): string =>
    error instanceof Error ? error.message : String(error)
