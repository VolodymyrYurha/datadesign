import { useEffect, type ComponentType } from "react";
import { QueryInspector } from "./components/QueryInspector";
import { usePersistentState } from "./hooks/usePersistentState";
import { CoursePage, CoursesPage } from "./pages/CoursesPage";
import { ProfessorPage, ProfessorsPage } from "./pages/ProfessorsPage";
import { ProgramPage, ProgramsPage } from "./pages/ProgramsPage";
import { StudentPage, StudentsPage } from "./pages/StudentsPage";
import { GraphPage } from "./pages/GraphPage";
import { LogPage, LogsPage } from "./pages/LogsPage";
import { AnalyticsPage } from "./pages/AnalyticsPage";
import { Link, navigate, useLocation } from "./router";
import { StatusPage } from "./pages/StatusPage";
import { UiKitPage } from "./pages/UiKitPage";
import { IconButton, Icons, UsiLogo, cx, type IconName } from "./ui";

interface PageDef {
  label: string;
  group: "Browse" | "Explore" | "System";
  icon: IconName;
  component: ComponentType;
  /** Full page of one item, at /<key>/<id> (the "Open as page" target of the details modal). */
  detail?: ComponentType<{ id: string }>;
  /** Left out of the sidebar, but its URL still works (e.g. /uikit). */
  hidden?: boolean;
}

// Add a new feature page here (one line), see ADDING-A-FEATURE.md. The key is the URL: /professors, /courses/<id>.
const pages = {
  professors: {
    label: "Professors",
    group: "Browse",
    icon: "professors",
    component: ProfessorsPage,
    detail: ProfessorPage,
  },
  students: {
    label: "Students",
    group: "Browse",
    icon: "students",
    component: StudentsPage,
    detail: StudentPage,
  },
  programs: {
    label: "Programs",
    group: "Browse",
    icon: "programs",
    component: ProgramsPage,
    detail: ProgramPage,
  },
  courses: {
    label: "Courses",
    group: "Browse",
    icon: "courses",
    component: CoursesPage,
    detail: CoursePage,
  },
  graph: {
    label: "Graph",
    group: "Explore",
    icon: "graph",
    component: GraphPage,
  },
  logs: {
    label: "Logs",
    group: "System",
    icon: "logs",
    component: LogsPage,
    detail: LogPage,
  },
  analytics: {
    label: "Analytics",
    group: "System",
    icon: "analytics",
    component: AnalyticsPage,
  },
  health: {
    label: "Health",
    group: "System",
    icon: "status",
    component: StatusPage,
  },
  uikit: {
    label: "UI kit",
    group: "System",
    icon: "uikit",
    component: UiKitPage,
    hidden: true,
  },
} satisfies Record<string, PageDef>;

type PageKey = keyof typeof pages;
const groups = ["Browse", "Explore", "System"] as const;
// Old URLs that moved, so bookmarks keep working.
const aliases: Record<string, PageKey> = { status: "health" };
const DEFAULT_PAGE: PageKey = "professors";
const isPageKey = (k: string | undefined): k is PageKey =>
  k != null && k in pages;
const docsUrl =
  import.meta.env.VITE_API_DOCS_URL ?? "http://localhost:8080/scalar";

/**
 * Shell: left sidebar (220px, folds to 64px icons) | page | query inspector (400px, folds to a 48px rail).
 * Both fold states are remembered in localStorage.
 */
export default function App() {
  // The URL decides what is shown: /courses = list, /courses/35265626 = that course's page.
  const { path, segments } = useLocation();
  const page: PageKey = isPageKey(segments[0]) ? segments[0] : DEFAULT_PAGE;
  const detailId = segments[1];
  const def: PageDef = pages[page];
  const Detail = detailId ? def.detail : undefined;
  useEffect(() => {
    if (!isPageKey(segments[0]))
      navigate(`/${aliases[segments[0] ?? ""] ?? DEFAULT_PAGE}`, {
        replace: true,
      });
  }, [segments[0]]); // eslint-disable-line react-hooks/exhaustive-deps
  // A new page starts at the top (a modal opening does not change the path, so it keeps the scroll).
  useEffect(() => {
    document.querySelector("main")?.scrollTo({ top: 0 });
  }, [path]);
  const [navFolded, setNavFolded] = usePersistentState("ui.navFolded", false);
  const [inspectorFolded, setInspectorFolded] = usePersistentState(
    "ui.inspectorFolded",
    false,
  );
  const Page = def.component;

  return (
    <div
      className="grid h-screen overflow-hidden transition-[grid-template-columns] duration-200"
      style={{
        gridTemplateColumns: `${navFolded ? 64 : 220}px minmax(0,1fr) ${inspectorFolded ? 48 : 400}px`,
        // One row exactly the window's height: a long inspector list scrolls inside instead of stretching the page.
        gridTemplateRows: "minmax(0, 1fr)",
      }}
    >
      <nav className="flex min-w-0 flex-col border-r border-line bg-surface">
        <div
          className={cx(
            "flex items-center gap-2 py-4",
            navFolded ? "justify-center" : "px-4",
          )}
        >
          <UsiLogo className="size-8" />
          {!navFolded && (
            <span className="truncate text-sm font-semibold">
              USIverse
            </span>
          )}
        </div>

        <div
          className={cx(
            "flex-1 py-2",
            navFolded ? "space-y-2.5 px-3" : "space-y-4 px-2",
          )}
        >
          {groups.map((g) => (
            <div
              key={g}
              className={cx(
                "space-y-0.5",
                navFolded && "flex flex-col items-center",
              )}
            >
              {navFolded ? (
                <div className="mb-1.5 h-px w-6 bg-line" />
              ) : (
                <div className="px-2 pb-1 text-[11px] font-semibold tracking-wide text-muted uppercase">
                  {g}
                </div>
              )}
              {(Object.keys(pages) as PageKey[])
                .filter(
                  (k) =>
                    pages[k].group === g && !(pages[k] as PageDef).hidden,
                )
                .map((key) => {
                  const Icon = Icons[pages[key].icon];
                  const active = key === page;
                  return (
                    <Link
                      key={key}
                      to={`/${key}`}
                      title={navFolded ? pages[key].label : undefined}
                      aria-label={pages[key].label}
                      className={cx(
                        "flex items-center rounded-control text-sm transition-colors",
                        navFolded
                          ? "size-10 justify-center"
                          : "w-full gap-2.5 px-2 py-1.5",
                        active
                          ? "bg-brand-50 font-medium text-brand-700"
                          : "text-slate-600 hover:bg-slate-50 hover:text-ink",
                      )}
                    >
                      <Icon
                        className={cx(
                          "size-[18px]",
                          active ? "text-brand-700" : "text-muted",
                        )}
                      />
                      {!navFolded && (
                        <span className="truncate">{pages[key].label}</span>
                      )}
                    </Link>
                  );
                })}
            </div>
          ))}
        </div>

        <div
          className={cx(
            "flex items-center gap-1 border-t border-line py-2 text-xs text-muted",
            navFolded ? "flex-col" : "px-2",
          )}
        >
          <a
            href={docsUrl}
            target="_blank"
            rel="noreferrer"
            title="API docs"
            aria-label="API docs"
            className={cx(
              "flex items-center rounded-control text-sm text-slate-600 transition-colors hover:bg-slate-50 hover:text-ink",
              navFolded
                ? "size-8 justify-center"
                : "min-w-0 flex-1 gap-2.5 px-2 py-1.5",
            )}
          >
            <Icons.external className="size-[18px] shrink-0 text-muted" />
            {!navFolded && <span className="truncate">API docs</span>}
          </a>
          <IconButton
            icon={navFolded ? "foldRight" : "foldLeft"}
            label={navFolded ? "Expand sidebar" : "Collapse sidebar"}
            onClick={() => setNavFolded(!navFolded)}
          />
        </div>
      </nav>

      <main className="min-w-0 overflow-y-auto p-6">
        {Detail && detailId ? (
          <Detail key={detailId} id={detailId} />
        ) : (
          <Page />
        )}
      </main>

      <QueryInspector
        folded={inspectorFolded}
        onToggle={() => setInspectorFolded(!inspectorFolded)}
      />
    </div>
  );
}
