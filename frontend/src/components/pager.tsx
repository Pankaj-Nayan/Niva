import { Button } from "./ui";

export function Pager({ page, pages, onChange }: { page: number; pages: number; onChange: (page: number) => void }) {
  if (pages <= 1) {
    return null;
  }
  return (
    <nav aria-label="Pages" className="mt-4 flex items-center gap-3">
      <Button disabled={page === 0} onClick={() => onChange(page - 1)}>
        Previous
      </Button>
      <p>
        Page {page + 1} of {pages}
      </p>
      <Button disabled={page + 1 >= pages} onClick={() => onChange(page + 1)}>
        Next
      </Button>
    </nav>
  );
}
