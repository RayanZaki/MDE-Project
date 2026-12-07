"use strict";

// Render resolved VIR. The editor owns source navigation.
function renderVisualization(container, artifact, inspect) {
  const view = artifact.views[0];
  if (view.type === "sequence") {
    renderTimeline(container, view, inspect);
    return;
  }
  const node = (tag, text, className) => {
    const item = document.createElement(tag);
    if (text != null) item.textContent = text;
    if (className) item.className = className;
    return item;
  };
  const svg = (tag, attributes, text) => {
    const item = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [name, value] of Object.entries(attributes)) item.setAttribute(name, value);
    if (text != null) item.textContent = text;
    return item;
  };
  const names = {SWE_AGENT: "SWE-agent", OPENHANDS: "OpenHands"};
  const palette = ["#6798e2", "#68a66d", "#be87d2", "#d9a36d", "#53b3b3"];
  const color = (group, index) => ({SWE_AGENT: "#316cc0", OPENHANDS: "#478b4a"})[group] ?? palette[index % palette.length];
  const number = new Intl.NumberFormat(undefined, {maximumFractionDigits: 2});
  const percentage = view.aggregation === "share" || view.aggregation === "frequency";
  const valueLabel = value => value == null ? "Unavailable" : number.format(value * (percentage ? 100 : 1)) + (percentage ? "%" : "");
  const category = row => row.category ?? "[" + number.format(row.start) + ", " + number.format(row.end)
    + (row.end === maxEnd ? "]" : ")");
  const maxEnd = Math.max(...view.rows.map(row => row.end ?? -Infinity));
  const key = row => row.category ?? JSON.stringify([row.start, row.end]);
  const groupName = group => names[group] ?? group;
  const summary = node("p", null, "chart-summary");
  const quantity = (count, singular, plural = singular + "s") => count + " " + (count === 1 ? singular : plural);
  summary.textContent = view.groups.map(group => groupName(group.name) + " · "
    + quantity(group.trajectories, "trajectory", "trajectories") + " · " + quantity(group.tasks, "task")
    + (group.missing ? " · " + group.missing + " missing" : "")).join(" / ");
  const plot = node("div", null, "chart-plot");
  const legend = node("div", null, "chart-legend");
  const values = node("details", null, "chart-values");
  const table = node("table");
  const headings = table.createTHead().insertRow();
  for (const label of ["Category or bin", "Series", "Value", "Count", "Denominator"]) {
    const cell = node("th", label);
    cell.scope = "col";
    headings.append(cell);
  }
  const valuesBody = table.createTBody();
  values.append(node("summary", "Chart values"), table);
  const evidence = node("section", null, "chart-evidence");
  evidence.setAttribute("aria-live", "polite");
  const enabled = new Set(view.groups.map(group => group.name));
  const tooltip = node("output", null, "chart-tooltip");
  tooltip.hidden = true;
  container.replaceChildren(summary, plot, legend, evidence, values);

  function describe(row) {
    const denominator = view.chart === "histogram" ? "valid " + (view.unit === "step" ? "steps" : "trajectories")
      : view.aggregation === "share" ? "selected steps" : "eligible trajectories";
    return [category(row) + " · " + groupName(row.group), view.axes.y.label + " " + valueLabel(row.value),
      row.count + " matches · " + row.denominator + " " + denominator];
  }

  function select(row, mark) {
    for (const other of plot.querySelectorAll("[aria-pressed=true]")) other.setAttribute("aria-pressed", "false");
    mark.setAttribute("aria-pressed", "true");
    const [heading, value, denominator] = describe(row);
    evidence.replaceChildren(node("h3", heading), node("p", value + " · " + denominator));
    if (!row.evidence.length) evidence.append(node("p", "No contributing observations."));
    const byTrajectory = new Map();
    for (const reference of row.evidence) {
      if (!byTrajectory.has(reference.trajectory)) byTrajectory.set(reference.trajectory, []);
      byTrajectory.get(reference.trajectory).push(reference);
    }
    for (const [trajectory, references] of byTrajectory) {
      const list = node("details");
      list.open = byTrajectory.size === 1;
      list.append(node("summary", trajectory + " · " + quantity(references.length, "reference")));
      references.forEach((reference, index) => {
        const button = node("button", "Inspect reference " + (index + 1), "chart-link");
        button.type = "button";
        button.title = reference.fragment ?? trajectory;
        button.addEventListener("click", () => inspect(reference, artifact.declaration));
        list.append(button);
      });
      evidence.append(list);
    }
    evidence.scrollIntoView({block: "nearest"});
  }

  function draw() {
    plot.replaceChildren();
    tooltip.hidden = true;
    evidence.replaceChildren();
    valuesBody.replaceChildren();
    for (const row of view.rows.filter(row => enabled.has(row.group))) {
      const cells = valuesBody.insertRow();
      for (const value of [category(row), groupName(row.group), valueLabel(row.value), row.count, row.denominator]) {
        cells.insertCell().textContent = value;
      }
    }
    const categories = [...new Map(view.rows.map(row => [key(row), row])).values()];
    if (!categories.length || !enabled.size) {
      plot.append(node("p", !categories.length ? "No observations for this view." : "Select an agent to show its values.", "chart-empty"));
      return;
    }
    const width = Math.max(600, 108 + categories.length * 60);
    const height = 348, left = 79, top = 20, bottom = 276, right = width - 18;
    const span = (right - left) / categories.length;
    const max = Math.max(0, ...view.rows.map(row => row.value ?? 0));
    const unit = percentage ? 0.25 : Math.pow(10, Math.floor(Math.log10(max / 4 || 1)));
    const interval = percentage ? unit : Math.max(view.aggregation === "count" ? 1 : 0,
      Math.ceil((max / 4 || 1) / unit) * unit);
    const ceiling = Math.max(interval, Math.ceil(max / interval) * interval);
    const scale = value => bottom - (bottom - top) * value / ceiling;
    const graphic = svg("svg", {viewBox: "0 0 " + width + " " + height, role: "group",
      "aria-label": view.title + " " + view.chart});
    graphic.style.minWidth = Math.min(width, Math.max(500, categories.length * 53)) + "px";
    for (let tick = 0; tick <= Math.round(ceiling / interval); tick++) {
      const value = tick * interval;
      const y = scale(value);
      graphic.append(svg("line", {x1: left, x2: right, y1: y, y2: y, class: "chart-grid"}),
        svg("text", {x: left - 10, y: y + 4, "text-anchor": "end", class: "chart-tick"}, valueLabel(value)));
    }
    graphic.append(svg("text", {x: 16, y: (top + bottom) / 2, transform: "rotate(-90 16 " + ((top + bottom) / 2) + ")",
      "text-anchor": "middle", class: "chart-axis"}, view.axes.y.label));
    graphic.append(svg("text", {x: (left + right) / 2, y: height - 9, "text-anchor": "middle", class: "chart-axis"}, view.axes.x.label));
    const visible = view.groups.filter(group => enabled.has(group.name));
    const barWidth = Math.min(view.chart === "histogram" ? 150 : 80, span * 0.78 / visible.length);
    const rows = new Map(view.rows.map(row => [JSON.stringify([key(row), row.group]), row]));
    categories.forEach((entry, index) => {
      const center = left + span * (index + 0.5);
      const label = category(entry);
      const axis = svg("text", {x: center, y: bottom + 22, "text-anchor": "middle", class: "chart-tick"},
        label.length > 20 ? label.slice(0, 18) + "…" : label);
      axis.append(svg("title", {}, label));
      graphic.append(axis);
      visible.forEach((group, offset) => {
        const row = rows.get(JSON.stringify([key(entry), group.name]));
        if (!row || row.value == null) return;
        const x = center + (offset - visible.length / 2) * barWidth + 1;
        const y = Math.min(bottom - 2, scale(row.value));
        const mark = svg("rect", {x, y, width: Math.max(1, barWidth - 2), height: bottom - y,
          rx: 5, fill: color(group.name, view.groups.indexOf(group)), tabindex: "0", role: "button",
          "aria-pressed": "false", "aria-label": describe(row).join(". "), class: "chart-mark"});
        const hint = () => {
          tooltip.replaceChildren(...describe(row).map(line => node("span", line)));
          tooltip.hidden = false;
          const bounds = mark.getBoundingClientRect();
          const parent = plot.getBoundingClientRect();
          tooltip.style.left = Math.max(4, Math.min(plot.clientWidth - tooltip.offsetWidth - 4,
            bounds.left - parent.left + bounds.width * 0.5)) + plot.scrollLeft + "px";
          tooltip.style.top = Math.max(4, bounds.top - parent.top + plot.scrollTop - tooltip.offsetHeight - 7) + "px";
        };
        mark.addEventListener("pointerenter", hint);
        mark.addEventListener("focus", hint);
        mark.addEventListener("pointerleave", () => { if (document.activeElement !== mark) tooltip.hidden = true; });
        mark.addEventListener("blur", () => { tooltip.hidden = true; });
        mark.addEventListener("click", () => select(row, mark));
        mark.addEventListener("keydown", event => {
          if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            select(row, mark);
          }
        });
        graphic.append(mark);
      });
    });
    plot.append(graphic, tooltip);
  }

  for (const [index, group] of view.groups.entries()) {
    const button = node("button", groupName(group.name), "chart-series");
    button.type = "button";
    button.style.setProperty("--series", color(group.name, index));
    button.setAttribute("aria-pressed", "true");
    button.addEventListener("click", () => {
      if (enabled.has(group.name)) enabled.delete(group.name);
      else enabled.add(group.name);
      button.setAttribute("aria-pressed", String(enabled.has(group.name)));
      draw();
    });
    legend.append(button);
  }
  draw();
}

function renderTimeline(container, view, inspect) {
  container.replaceChildren();
  if (!view.nodes.length) {
    container.append(element("p", "No steps matched in this trajectory.", "chart-empty"));
    return;
  }
  const viewport = element("div", null, "timeline-viewport");
  const layout = element("div", null, "timeline-layout");
  layout.style.gridTemplateColumns = "repeat(" + view.nodes.length + ", 124px)";
  viewport.append(layout);
  const details = element("section", null, "chart-evidence");
  details.setAttribute("aria-label", "Timeline evidence");
  details.setAttribute("aria-live", "polite");
  const positions = new Map(view.nodes.map((node, index) => [node.id, index]));
  const bounds = view.groups.map(group => ({
    group, start: positions.get(group.members[0]), end: positions.get(group.members.at(-1))
  }));
  const parents = new Map();
  for (const group of view.groups) {
    for (const child of group.children) {
      const list = parents.get(child) ?? [];
      list.push(group.id);
      parents.set(child, list);
    }
  }
  const depths = new Map();
  function depth(id) {
    if (!depths.has(id)) {
      depths.set(id, Math.max(0, ...(parents.get(id) ?? []).map(parent => depth(parent) + 1)));
    }
    return depths.get(id);
  }
  bounds.sort((a, b) => depth(a.group.id) - depth(b.group.id) || a.start - b.start || b.end - a.end);
  const lanes = [];
  const placed = new Map();
  const nodeButtons = new Map();
  let active;

  function select(item, button, members) {
    active?.setAttribute("aria-pressed", "false");
    active = button;
    active.setAttribute("aria-pressed", "true");
    const membership = new Set(members);
    for (const [id, target] of nodeButtons) target.classList.toggle("timeline-member-selected", membership.has(id));
    const title = element("strong", timelineLabel(item));
    const link = element("button", "Open model evidence", "chart-link");
    link.type = "button";
    link.addEventListener("click", () => inspect(item.evidence));
    details.replaceChildren(title, document.createElement("br"), link);
    if (members.length) {
      const labels = members.map(id => {
        const node = view.nodes[positions.get(id)];
        return node.position + ". " + timelineLabel(node);
      });
      details.append(element("p", "Matched steps — " + labels.join(", ")));
    }
  }

  for (const {group, start, end} of bounds) {
    let lane = Math.max(0, ...(parents.get(group.id) ?? []).map(parent => placed.get(parent) + 1));
    while (lanes[lane]?.some(([left, right]) => start <= right && left <= end)) lane++;
    (lanes[lane] ??= []).push([start, end]);
    placed.set(group.id, lane);
    const button = element("button", null, "timeline-group");
    button.type = "button";
    button.style.gridColumn = (start + 1) + " / " + (end + 2);
    button.style.gridRow = lane + 1;
    button.dataset.tone = timelineTone(group.outcome);
    button.setAttribute("aria-pressed", "false");
    button.title = timelineLabel(group);
    button.append(element("span", timelineLabel(group), "timeline-group-label"));
    const strip = element("span", null, "timeline-members");
    strip.setAttribute("aria-hidden", "true");
    strip.style.gridTemplateColumns = "repeat(" + (end - start + 1) + ", 1fr)";
    for (const id of group.members) {
      const block = element("span");
      block.style.gridColumn = positions.get(id) - start + 1;
      strip.append(block);
    }
    button.append(strip);
    button.addEventListener("click", () => select(group, button, group.members));
    layout.append(button);
  }
  const row = lanes.length + 1;
  for (const edge of view.edges) {
    const rail = element("span", null, "timeline-rail");
    rail.setAttribute("aria-hidden", "true");
    rail.style.gridColumn = (positions.get(edge.from) + 1) + " / " + (positions.get(edge.to) + 2);
    rail.style.gridRow = row;
    layout.append(rail);
  }
  for (const [index, step] of view.nodes.entries()) {
    const button = element("button", null, "timeline-node");
    button.type = "button";
    button.style.gridColumn = index + 1;
    button.style.gridRow = row;
    button.dataset.side = index % 2 ? "bottom" : "top";
    button.dataset.tone = timelineTone(step.outcome, step.kind);
    button.title = step.position + ". " + timelineLabel(step);
    button.setAttribute("aria-label", button.title);
    button.setAttribute("aria-pressed", "false");
    button.append(element("span", step.label, "timeline-node-label"), element("span", null, "timeline-dot"));
    if (step.outcome) button.querySelector(".timeline-node-label").append(element("small", step.outcome));
    button.addEventListener("click", () => select(step, button, []));
    nodeButtons.set(step.id, button);
    layout.append(button);
  }
  container.append(element("p", view.nodes.length + (view.nodes.length === 1 ? " step" : " steps")
    + (view.groups.length ? " · " + view.groups.length + (view.groups.length === 1 ? " match" : " matches") : ""),
    "chart-summary"), viewport, details);
}

function timelineLabel(item) {
  return item.outcome ? item.label + " · " + item.outcome : item.label;
}

function timelineTone(outcome, kind) {
  switch (outcome?.toLowerCase()) {
    case "pass": case "passed": case "success": return "passed";
    case "fail": case "failed": case "error": return "failed";
    default: return kind === "EDIT" ? "edit" : "neutral";
  }
}
