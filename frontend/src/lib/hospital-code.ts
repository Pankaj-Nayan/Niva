/** The code in what a patient typed or pasted: the code itself, or a link to the hospital's patient page or chat. */
export function hospitalCode(input: string): string | undefined {
  const text = input.trim().toLowerCase();
  const code = /\/(?:patient|chat)\/([^/?#\s]+)/.exec(text)?.[1] ?? text;
  return /^[a-z0-9]+(-[a-z0-9]+)*$/.test(code) ? code : undefined;
}
