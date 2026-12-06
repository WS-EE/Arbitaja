---
name: mermaid-diagrams
description: Standards and best practices for creating Mermaid diagrams. Use when creating, modifying, or reviewing Mermaid diagrams in documentation, architecture docs, flowcharts, or system overviews.
---

# Mermaid Diagram Standards

## Diagram Title and Structure

- **ALWAYS** include diagram title using `---` syntax
- Use descriptive titles that explain the diagram purpose
- Use meaningful node IDs and labels

```mermaid
---
title: Arbitaja production deployment
---
graph TB
    subgraph Clients["📱 Clients"]
        Browser["📱 «web»<br/>Browser"]
    end
```

## Visual Style Guidelines

### Color Scheme and Fills

- **PREFER** transparent backgrounds (`fill:none`) for clean look
- Use colored borders (`stroke:#color`) to differentiate component types
- Reserve light background fills only for special groupings that need emphasis

### Text and Readability

- Avoid forcing text color; let Mermaid/theme handle text where possible
- Prefer light fills for nodes/containers (`fill:#f8f9fa`) for readability across themes
- When using colored fills, explicitly set dark text color for contrast (`color:#111111`)
- Avoid dark background fills
- Test readability in both dark editors and white document exports

### Border Styles

Use **different stroke widths** to show importance hierarchy:

| Width | Usage |
| :--- | :--- |
| `stroke-width:3px` | Critical components (the SSL proxy, the backend, the database) |
| `stroke-width:2px` | Standard components |
| `stroke-width:1px` | Supporting elements (networks, containers) |

Use **consistent colors** for similar component types:

| Color | Usage |
| :--- | :--- |
| Blue `#01579b` | Backend services and modules, the Docker host |
| Red `#c92a2a` | PostgreSQL and database tables |
| Green `#20a39e` | nginx proxies and the frontend container, visibility steps |
| Purple `#8c7ae6` | Shared code (`common`) |
| Yellow `#ffcc02` | Scripts and automation (curl, Ansible) |

## Icons and Emojis

**ALWAYS** use emojis with consistent mapping:

| Emoji | Component Type |
| :--- | :--- |
| 🏗️ | Applications/Systems |
| 🖥️ | Virtual Machines |
| 🗄️ | Databases |
| ⚖️ | Load Balancers/VIPs |
| 🔗 | Proxies/Connections |
| 🤖 | Automation/Management |
| 🔧 | Tools/Utilities |
| 🌐 | Networks/VLANs |
| 🏢 | Data Centers/Locations |
| 💾 | Storage/Data |
| 📱 | User Applications |

## Node Naming and Labels

- Include **hostnames, ports, and versions** where relevant
- Use the real container names (`frontend`, `backend`, `postgresql`, `dev_proxy`) and ports; use `yourdomain.ee` for the public host
- **Follow UML stereotypes** using `«stereotype»` notation

```mermaid
Database["🗄️ «database server»<br/>postgresql: PostgreSQL 17<br/>Port 5432 (internal)"]
```

## Subgraph Organization

- Give subgraphs **descriptive names** with emojis
- **Use direction directives** (`direction TB`) for better layout control
- **Include spacer elements** to ensure adequate container height
- **Prioritize vertical layout** (top-to-bottom) over horizontal for better page fitting
- **Avoid horizontal sprawl** — keep diagrams compact horizontally

```mermaid
subgraph Host["🖥️ Docker host"]
    direction TB
    subgraph Compose["🏗️ prod containers"]
        direction TB
        Compose_Spacer1[" "]
        Database["🗄️ «database server»<br/>postgresql: PostgreSQL 17"]
        Compose_Spacer2[" "]
    end
    Host_Spacer[" "]
end

%% Hide spacer elements, and drop the default yellow subgraph fill
classDef spacer fill:none,stroke:none,color:transparent
classDef group fill:none,stroke:#01579b,stroke-width:1px
class Compose_Spacer1,Compose_Spacer2,Host_Spacer spacer
class Host,Compose group
```

## Connection Types

- **Solid arrows** (`-->`) for primary data flow
- **Dotted arrows** (`-.->`) for storage, secondary or ignored relationships (for example, inheritance that checks don't follow)
- **Label relationships** using `|"«relationship»"|` notation
- **Comments** using `%%` to group related connections

```mermaid
%% Primary data flow
Browser --> SSLProxy
%% Storage relationship
Database -.->|"«deployed on»"| DataDir
%% Usage relationship
Scoring -->|"«uses» permission check"| Pam
```

## Class Definitions

- Define **all styling classes** at the end of the diagram
- Apply classes systematically to all relevant nodes

```mermaid
classDef vm fill:#f8f9fa,stroke:#01579b,stroke-width:2px
classDef pg fill:#f8f9fa,stroke:#c92a2a,stroke-width:3px
classDef app fill:#f8f9fa,stroke:#495057,stroke-width:2px

class Host vm
class Database pg
class Frontend,Backend app
```

### Colored Component Palettes (recommended)

Use light pastel fills with dark text color for contrast in both themes:

```mermaid
classDef web fill:#e3f2fd,stroke:#01579b,stroke-width:2px,color:#111111
classDef api fill:#e8f5e9,stroke:#2e7d32,stroke-width:2px,color:#111111
classDef db  fill:#fff3e0,stroke:#ef6c00,stroke-width:3px,color:#111111
classDef queue fill:#f3e5f5,stroke:#6a1b9a,stroke-width:2px,color:#111111
```

### Cross-theme Safety

For diagrams with many unclassified nodes, set a light default fill:

```mermaid
classDef default fill:#f8f9fa
```

## UML Standards Integration

### UML Stereotypes

| Stereotype | Usage |
| :--- | :--- |
| `«application tier»` | Application layer groupings |
| `«web»` | Web applications |
| `«api»` | API services |
| `«service»` | Background services |
| `«load balancer»` | Load balancing components |
| `«database server»` | Database engines |
| `«connection pooler»` | Database connection pools |
| `«cluster manager»` | Cluster management services |
| `«distributed store»` | Distributed storage systems |
| `«virtual machine»` | Virtual machine instances |
| `«data center»` | Data center locations |
| `«network»` | Network segments |
| `«schema»` | Database schemas |

### UML Relationship Labels

| Label | Usage |
| :--- | :--- |
| `«manages»` | Management relationships |
| `«replication»` | Data replication |
| `«deployed on»` | Deployment relationships |
| `«depends on»` | Dependency relationships |
| `«uses»` | Usage relationships |
| `«inherits»` | Inheritance relationships |

## Critical Rules

- **ALWAYS** include a `---` title block and use descriptive titles
- **ALWAYS** use emojis consistently per the mapping above
- **ALWAYS** define classDef styles at the end and apply them to all nodes
- **ALWAYS** use UML `«stereotype»` notation for component identification
- **PREFER** vertical (TB) layout over horizontal to fit documentation pages
- **PREFER** light fills (`fill:#f8f9fa`) or `fill:none` with colored strokes
- **NEVER** use bright/dark background fills that harm readability
- **NEVER** use generic node names (A, B, C) without descriptive labels
- Use real container names, not invented hostnames

## In This Repository

### Where diagrams go

Diagrams are Mermaid blocks inside the `docs/` page they explain, so agents can read them as text. Don't use draw.io in `docs/`; see the `drawio-svg-diagrams` skill. The current diagrams are in:

- `docs/operations/deployment.md`
- `docs/admin/users-roles-permissions.md`
- `docs/admin/running-a-competition.md`
- `docs/app/add_history.md`
- `docs/contributing.md`

A diagram describes code, so update it in the same change as the code, like the text around it.

### Render before finishing

```bash
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:/data" -v /tmp:/out minlag/mermaid-cli:11.4.2 -i /data/docs/<page>.md -o /out/check.md
```

The command renders every Mermaid block in the page and fails on a syntax error. Open the generated SVG, or render one block to PNG, and look at it: a diagram that parses can still be unreadable.

### Pitfalls found when rendering

- **URL-like text in a label** (`https://...`) renders as "Unsupported markdown: link". Leave the scheme out of labels.
- **Subgraph titles** are cut after a `«stereotype»` and drop any line after `<br/>`. Use a short, single-line plain name with an emoji, and put stereotypes on nodes only.
- **Subgraphs default to a yellow fill.** Give each subgraph a class such as `classDef group fill:none,stroke:#01579b,stroke-width:1px`.
- **Long decision chains drawn with `{}` diamonds** become very tall. Use rectangles with a question mark, and send the error branches to shared result nodes.
- **Many edges into one subgraph** tangle. Draw one edge from the subgraph itself instead (`Backend --> Database`).
