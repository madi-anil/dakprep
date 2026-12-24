export type PracticeIntent =
  | { kind: 'section'; id: string }
  | { kind: 'mistakes' }
  | { kind: 'bookmarks' }
  | null;

let intent: PracticeIntent = null;

/** Home screen shortcuts ask the Practice screen to start a specific session. */
export function setPracticeIntent(next: PracticeIntent) {
  intent = next;
}

export function peekPracticeIntent(): PracticeIntent {
  return intent;
}

export function clearPracticeIntent() {
  intent = null;
}
