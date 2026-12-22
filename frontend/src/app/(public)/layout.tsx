import type { ReactNode } from "react";

export default function PublicLayout({ children }: { children: ReactNode }) {
  return (
    <div className="grid min-h-dvh md:grid-cols-[minmax(16rem,2fr)_3fr]">
      <div className="flex items-end bg-gentian p-6 text-white md:p-10">
        <p className="text-5xl font-semibold [font-stretch:80%] md:text-7xl">Niva</p>
      </div>
      <main className="flex items-center p-6 md:p-16">
        <div className="w-full max-w-sm">{children}</div>
      </main>
    </div>
  );
}
