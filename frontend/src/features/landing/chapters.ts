/**
 * The landing story as data. Progress `p` runs from 0 to 5, one unit (one screen of scrolling) per chapter.
 * Within each unit things move for the first 70% and rest for the remaining 30%, so there is time to read.
 */
export const MOVE = 0.7

export const chapters = [
  // The word joiners (\u2060) stop "all-in-one" from breaking across lines at its hyphens.
  { title: 'CrewMate, the all-\u2060in-\u2060one platform for creators.', text: 'Ideas, hooks, scripts, calendar, tasks and analytics in one place. It all starts with a thought, so give yours somewhere to wait.' },
  { title: 'Turn that thought into something.', text: 'AI Studio offers hooks and angles on your idea. You keep the one that sounds like you.' },
  { title: 'Make room for the making.', text: 'Draft the script, make it yours, then reshape it for each place it belongs.' },
  { title: 'Know what’s next.', text: 'See today’s tasks and the week’s content together. Dotted is still loose. Solid is settled.' },
  { title: 'Create. Learn. Get better.', text: 'Connect YouTube to see what held attention, with a coach that turns it into the next idea.' },
]

/** x and y are percentages of the desk; one entry per state: loose, vault, studio, making, rhythm, growth. */
type State = [x: number, y: number, rotate: number, opacity: number]
export interface Slip {
  text: string
  hero?: boolean
  states: [State, State, State, State, State, State]
}

const gone = (x: number, y: number): State => [x, y, 0, 0]

export const slips: Slip[] = [
  { text: 'Why I stopped batch filming', hero: true, states: [[35, 40, -4, 1], [9.5, 23, 0, 1], [9.5, 27, 0, 1], [62, 20, 0, 1], [23, 57, 0, 1], [9.5, 67, 0, 1]] },
  { text: 'Desk tour, but honest', states: [[5, 9, -8, 1], [54, 23, 0, 1], gone(66, 20), gone(66, 20), [23, 21, 0, 1], gone(9, 30)] },
  { text: 'Reply to that one comment', states: [[64, 7, 5, 1], [9.5, 43, 0, 1], gone(9, 66), gone(9, 66), gone(23, 80), gone(23, 80)] },
  { text: 'Three tools I quit', states: [[65, 66, -3, 1], [54, 43, 0, 1], gone(66, 50), gone(66, 50), [23, 39, 0, 1], gone(9, 45)] },
  { text: 'Morning light test', states: [[6, 70, 6, 1], [9.5, 63, 0, 1], gone(9, 88), gone(9, 88), [23, 75, 0, 1], gone(9, 90)] },
  { text: 'Film the failed takes', states: [[36, 81, 3, 1], [54, 63, 0, 1], gone(66, 90), gone(66, 90), gone(40, 90), gone(40, 90)] },
]

/** Scroll positions where each state is reached and where it is left again. */
export const stops = chapters.flatMap((_, c) => [c, c + MOVE])

/** Values matching `stops`: chapter c moves from state c to state c + 1, which then rests. */
export const alongStops = <T,>(states: readonly T[]): T[] => chapters.flatMap((_, c) => [states[c], states[c + 1]])

export const ease = (t: number) => t * t * (3 - 2 * t)
