import { useState, type ReactNode } from 'react'
import { PositionBadge } from '../components/PositionBadge'
import {
  Alert,
  Badge,
  Button,
  Card,
  DataTable,
  DbBadge,
  DetailsPanel,
  FilterChips,
  Input,
  Modal,
  PageHeader,
  Icons,
  SearchInput,
  Section,
  Select,
  StatCard,
  Tabs,
  type Column,
} from '../ui'

/** Living style guide: every shared component with sample data. Mirrors the Figma "Design system" page. */
interface Row {
  id: string
  title: string
  credits: number
  semester: string
}

const rows: Row[] = [
  { id: 'c1', title: 'Data Design and Modeling', credits: 6, semester: 'Fall' },
  { id: 'c2', title: 'Machine Learning', credits: 6, semester: 'Fall' },
  { id: 'c3', title: 'Distributed Systems', credits: 6, semester: 'Spring' },
]

const columns: Column<Row>[] = [
  { header: 'Course', cell: (r) => <span className="font-medium">{r.title}</span> },
  { header: 'Semester', cell: (r) => <Badge>{r.semester}</Badge> },
  { header: 'ECTS', align: 'right', cell: (r) => r.credits },
]

const swatches = ['50', '100', '200', '300', '400', '500', '600', '700', '800', '900']

export function UiKitPage() {
  const [tab, setTab] = useState<'courses' | 'professors' | 'students'>('courses')
  const [search, setSearch] = useState('')
  const [inDescriptions, setInDescriptions] = useState(false)
  const [selected, setSelected] = useState<string | null>('c1')
  const [modal, setModal] = useState(false)
  const [chip, setChip] = useState<'all' | 'fall' | 'spring'>('all')
  const [program, setProgram] = useState('')

  return (
    <section className="space-y-8">
      <PageHeader title="UI kit" meta={<span>Shared components from src/ui</span>} />

      <Block title="Azure accent">
        <div className="flex overflow-hidden rounded-card border border-line">
          {swatches.map((s) => (
            <div key={s} className="flex-1">
              <div className="h-12" style={{ background: `var(--color-brand-${s})` }} />
              <div className="bg-surface py-1 text-center text-[11px] text-muted">{s}</div>
            </div>
          ))}
        </div>
      </Block>

      <Block title="Buttons">
        <div className="flex flex-wrap items-center gap-2">
          <Button>Primary</Button>
          <Button variant="secondary">Secondary</Button>
          <Button variant="ghost">Ghost</Button>
          <Button loading>Loading</Button>
          <Button disabled>Disabled</Button>
          <Button size="sm">Small</Button>
        </div>
      </Block>

      <Block title="Inputs">
        <div className="grid max-w-2xl gap-3 sm:grid-cols-2">
          <SearchInput
            value={search}
            onChange={setSearch}
            placeholder="Search courses"
            toggles={[
              {
                icon: <Icons.description className="size-4" />,
                label: 'Also search descriptions',
                active: inDescriptions,
                onChange: setInDescriptions,
              },
            ]}
          />
          <Input placeholder="Plain input" />
        </div>
      </Block>

      <Block title="Badges">
        <div className="flex flex-wrap gap-2">
          <DbBadge db="neo4j" />
          <DbBadge db="mongodb" />
          <DbBadge db="elasticsearch" />
          <Badge>neutral</Badge>
          <Badge tone="brand">director</Badge>
          <Badge tone="success">200</Badge>
          <Badge tone="warning">slow</Badge>
          <Badge tone="danger">500</Badge>
        </div>
      </Block>

      <Block title="Tabs">
        <Tabs
          items={[
            { key: 'courses', label: 'Courses', count: 142 },
            { key: 'professors', label: 'Professors', count: 61 },
            { key: 'students', label: 'Students', count: 500 },
          ]}
          active={tab}
          onChange={setTab}
        />
      </Block>

      <Block title="Filters: chips + select">
        <div className="flex flex-wrap items-center gap-3">
          <FilterChips
            value={chip}
            onChange={setChip}
            options={[
              { key: 'all', label: 'All semesters' },
              { key: 'fall', label: '❄️ Fall' },
              { key: 'spring', label: '☀️ Spring' },
            ]}
          />
          <Select
            className="w-72"
            label="Program"
            value={program}
            onChange={setProgram}
            options={[
              { value: '', label: 'All programs' },
              { value: 'p1', label: 'MSc in Artificial Intelligence' },
            ]}
          />
          <Badge tone="danger">compulsory</Badge>
          <Badge tone="brand">elective</Badge>
        </div>
      </Block>

      <Block title="Position badges (seniority, cold to hot)">
        <div className="flex flex-wrap gap-2">
          {['Ph.D. Student', 'Post-doc', 'Lecturer', 'Adjunct Professor', 'Assistant Professor', 'Associate Professor', 'Full Professor', ''].map((p) => (
            <PositionBadge key={p} position={p} />
          ))}
        </div>
      </Block>

      <Block title="Cards">
        <div className="grid gap-4 sm:grid-cols-3">
          <StatCard label="Courses" value={142} hint="Faculty of Informatics" badge={<DbBadge db="mongodb" />} />
          <StatCard label="Prerequisite edges" value={318} badge={<DbBadge db="neo4j" />} />
          <StatCard label="Queries logged today" value="1,204" badge={<DbBadge db="elasticsearch" />} />
        </div>
      </Block>

      <Block title="Alerts">
        <div className="space-y-2">
          <Alert>The UI is read-only. Edits go through the admin API.</Alert>
          <Alert tone="danger">Backend error: connection refused. Is the API running on port 8080?</Alert>
        </div>
      </Block>

      <Block title="Table + details panel">
        <div className="grid gap-6 lg:grid-cols-[1fr_320px]">
          <DataTable columns={columns} rows={rows} rowKey={(r) => r.id} selectedKey={selected} onRowClick={(r) => setSelected(r.id)} />
          <DetailsPanel title="Data Design and Modeling" subtitle="Fall · 6 ECTS" badge={<DbBadge db="mongodb" />}>
            <Section title="Taught by">Marco Brambilla</Section>
            <Section title="Requires">
              <div className="flex gap-2">
                <Badge>Databases</Badge>
                <DbBadge db="neo4j" />
              </div>
            </Section>
            <Button variant="secondary" size="sm" onClick={() => setModal(true)}>
              Open modal
            </Button>
          </DetailsPanel>
        </div>
      </Block>

      <Modal open={modal} title="Course details" onClose={() => setModal(false)} onExpand={() => setModal(false)}>
        Modals are for focused reads (e.g. a full query or a student's transcript). Escape or the backdrop closes them.
      </Modal>
    </section>
  )
}

function Block({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card className="space-y-3 p-5">
      <h2 className="text-sm font-semibold">{title}</h2>
      {children}
    </Card>
  )
}
