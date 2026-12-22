/** The AI often repeats the hook as the first spoken line. Returns it only when it would not be said twice. */
export const openingLine = (hook: string, sections: { spokenText: string }[] | null | undefined) =>
  sections?.[0]?.spokenText.trim().startsWith(hook.trim()) ? null : hook
