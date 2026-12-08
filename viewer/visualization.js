"use strict";

function visualizationSvg(tag, attributes, text) {
  const item = document.createElementNS("http://www.w3.org/2000/svg", tag);
  for (const [name, value] of Object.entries(attributes)) item.setAttribute(name, value);
  if (text != null) item.textContent = text;
  return item;
}

function seriesName(group) {
  return {SWE_AGENT: "SWE-agent", OPENHANDS: "OpenHands"}[group] ?? group;
}

function themeColors(dark, light) {
  return document.documentElement.dataset.theme === "dark" ? dark : light;
}

function seriesColor(group, index) {
  const palette = themeColors(
    ["#6798e2", "#68a66d", "#be87d2", "#d9a36d", "#53b3b3"],
    ["#2f6fd0", "#2f8a5b", "#8a4fb0", "#b06a2c", "#2f8a8f"]
  );
  return themeColors(
    {SWE_AGENT: "#316cc0", OPENHANDS: "#478b4a"},
    {SWE_AGENT: "#2f6fd0", OPENHANDS: "#2f8a5b"}
  )[group] ?? palette[index % palette.length];
}

// Render resolved VIR. The editor owns source navigation.
function renderVisualization(container, artifact, inspect, compare = false) {
  const view = artifact.views[0];
  if (view.type === "sequence") {
    const colors = timelineColors(artifact.views);
    if (compare || artifact.views.length > 1) renderTimelineComparison(container, artifact.views, inspect, colors);
    else renderTimeline(container, view, inspect, colors);
    return;
  }
  if (view.type === "graph") {
    renderTransitionGraph(container, view, inspect);
    return;
  }
  if (view.type === "points") {
    renderPointChart(container, view, inspect);
    return;
  }
  const node = (tag, text, className) => {
    const item = document.createElement(tag);
    if (text != null) item.textContent = text;
    if (className) item.className = className;
    return item;
  };
  const svg = visualizationSvg;
  const number = new Intl.NumberFormat(undefined, {maximumFractionDigits: 2});
  const stacked = view.chart === "stacked";
  const percentage = view.aggregation === "share" || view.aggregation === "frequency";
  const valueLabel = value => value == null ? "Unavailable" : number.format(value * (percentage ? 100 : 1)) + (percentage ? "%" : "");
  const category = row => row.category ?? "[" + number.format(row.start) + ", " + number.format(row.end)
    + (row.end === maxEnd ? "]" : ")");
  const maxEnd = Math.max(...view.rows.map(row => row.end ?? -Infinity));
  const key = row => row.category ?? JSON.stringify([row.start, row.end]);
  const summary = node("div", null, "chart-summary chart-cohorts");
  const quantity = (count, singular, plural = singular + "s") => count + " " + (count === 1 ? singular : plural);
  view.groups.forEach((group, index) => {
    const cohort = node("div", null, "chart-cohort");
    cohort.style.setProperty("--series", seriesColor(group.name, index));
    const counts = [quantity(group.trajectories, "trajectory", "trajectories"), quantity(group.tasks, "task")];
    if (group.missing) counts.push(group.missing + " missing");
    cohort.append(node("strong", seriesName(group.name)), node("span", counts.join(", ")));
    summary.append(cohort);
  });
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
      : ["count", "share"].includes(view.aggregation) ? "selected steps" : "eligible trajectories";
    return [category(row) + " · " + seriesName(row.group), view.axes.y.label + " " + valueLabel(row.value),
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
      for (const value of [category(row), seriesName(row.group), valueLabel(row.value), row.count, row.denominator]) {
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
    const rows = new Map(view.rows.map(row => [JSON.stringify([key(row), row.group]), row]));
    const valueFor = (entry, group) => rows.get(JSON.stringify([key(entry), group.name]));
    const totalFor = (entry, groups) => groups.reduce((sum, group) => sum + (valueFor(entry, group)?.value ?? 0), 0);
    const max = stacked ? Math.max(...categories.map(entry => totalFor(entry, view.groups)))
      : Math.max(0, ...view.rows.map(row => row.value ?? 0));
    const unit = percentage ? 0.25 : Math.pow(10, Math.floor(Math.log10(max / 4 || 1)));
    const interval = percentage ? unit : Math.max(view.aggregation === "count" ? 1 : 0,
      Math.ceil((max / 4 || 1) / unit) * unit);
    const ceiling = Math.max(interval, Math.ceil(max / interval) * interval);
    const scale = value => bottom - (bottom - top) * value / ceiling;
    const graphic = svg("svg", {viewBox: "0 0 " + width + " " + height, role: "group",
      "aria-label": view.title + " " + view.chart});
    graphic.style.minWidth = Math.min(width, Math.max(410, categories.length * 53)) + "px";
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
    const columns = stacked ? 1 : visible.length;
    const barWidth = Math.min(view.chart === "histogram" ? 150 : 80, span * 0.78 / columns);
    categories.forEach((entry, index) => {
      const center = left + span * (index + 0.5);
      const label = category(entry);
      const axis = svg("text", {x: center, y: bottom + 22, "text-anchor": "middle", class: "chart-tick"},
        label.length > 20 ? label.slice(0, 18) + "…" : label);
      axis.append(svg("title", {}, label));
      graphic.append(axis);
      let cumulative = 0;
      visible.forEach((group, offset) => {
        const row = valueFor(entry, group);
        if (!row || row.value == null || (stacked && row.value === 0)) return;
        const x = center + ((stacked ? 0 : offset) - columns / 2) * barWidth + 1;
        const base = stacked ? scale(cumulative) : bottom;
        if (stacked) cumulative += row.value;
        const y = stacked ? scale(cumulative) : Math.min(bottom - 2, scale(row.value));
        const mark = svg("rect", {x, y, width: Math.max(1, barWidth - 2), height: base - y,
          rx: stacked ? 0 : 5, fill: seriesColor(group.name, view.groups.indexOf(group)), tabindex: "0", role: "button",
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
      if (stacked && cumulative > 0) {
        graphic.append(svg("text", {x: center, y: scale(cumulative) - 6, "text-anchor": "middle",
          class: "chart-tick", "aria-hidden": "true"}, valueLabel(cumulative)));
      }
    });
    plot.append(graphic, tooltip);
  }

  for (const [index, group] of view.groups.entries()) {
    const button = node("button", seriesName(group.name), "chart-series");
    button.type = "button";
    button.style.setProperty("--series", seriesColor(group.name, index));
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

function renderModelDiagram(container, steps, ids, selected, inspect, {
  stepCount = ids.length, stepWidth, kinds = [...new Set(ids.map(id => steps[id].kind))]
} = {}) {
  if (!ids.length) {
    container.append(element("p", "This trajectory has no steps.", "empty"));
    return;
  }
  const positioned = ids.map((id, index) => ({id, step: steps[id], position: index + 1}));

  const interval = stepCount <= 10 ? 1 : Math.max(5, Math.ceil(stepCount / 100) * 10);
  const axisEnd = Math.ceil(stepCount / interval) * interval;
  const viewport = element("div", null, "behavior-viewport");
  viewport.tabIndex = 0;
  viewport.setAttribute("role", "region");
  viewport.setAttribute("aria-label", "Trajectory steps");
  const grid = element("div", null, "behavior-grid");
  if (stepWidth === undefined) {
    const adjacent = positioned.some(({step}, index) => step.kind === positioned[index + 1]?.step.kind);
    stepWidth = adjacent ? 16 : 12;
  }
  grid.style.setProperty("--plot-min", (axisEnd * stepWidth + 24) + "px");
  const tracks = new Map();
  const colors = themeColors(
    ["#8095b1", "#3985ff", "#67b8bf", "#a966ff", "#e6ae65", "#d58bbc", "#a1b985"],
    ["#6f829b", "#2f6fd0", "#2f8a8f", "#7b4fc0", "#b06a2c", "#b0527a", "#6f8d3f"]
  );
  for (const [index, kind] of kinds.entries()) {
    const label = element("span", kind || "(empty kind)", "behavior-lane");
    const track = element("div", null, "behavior-track");
    track.style.setProperty("--marker", colors[index % colors.length]);
    tracks.set(kind, track);
    grid.append(label, track);
  }

  for (const {id, step, position} of positioned) {
    const tone = timelineTone(step.fields.outcome);
    const button = element("button", null, "behavior-mark");
    button.type = "button";
    button.dataset.kind = step.kind;
    button.dataset.tone = tone;
    button.dataset.step = id;
    button.style.setProperty("--position", position / axisEnd);
    const label = [stepLabel(step), step.fields.tool].filter(Boolean).join(" · ");
    button.title = "Step " + position + " · " + label;
    button.setAttribute("aria-label", button.title);
    button.setAttribute("aria-pressed", String(id === selected));
    button.addEventListener("click", () => inspect(id, button));
    tracks.get(step.kind).append(button);
  }

  const axis = element("div", null, "behavior-axis");
  for (let position = 0; position <= axisEnd; position += interval) {
    const tick = element("span", String(position), "behavior-tick");
    tick.style.setProperty("--position", position / axisEnd);
    axis.append(tick);
  }
  grid.append(element("span", "Step", "behavior-axis-label"), axis);
  viewport.append(grid);
  container.append(viewport);
  return viewport;
}

function renderTimelineComparison(container, views, inspect, colors) {
  container.replaceChildren();
  const columns = views.reduce((longest, view) => Math.max(longest, view.nodes.length), 0);
  const tracks = [];
  for (const view of views) {
    const heading = [view.agent ? seriesName(view.agent) : "Trajectory", view.task, view.trajectory]
      .filter(Boolean).join(" · ");
    const lane = element("section", null, "timeline-comparison-lane");
    lane.setAttribute("aria-label", heading);
    const timeline = element("div");
    lane.append(element("h3", heading, "timeline-comparison-heading"), timeline);
    container.append(lane);
    const track = renderTimeline(timeline, view, inspect, colors, columns);
    if (track) tracks.push(track);
  }
  for (const track of tracks) {
    track.addEventListener("scroll", () => {
      for (const other of tracks) {
        if (other.scrollLeft !== track.scrollLeft) other.scrollLeft = track.scrollLeft;
      }
    });
  }
}

function renderTimeline(container, view, inspect, colors, columns = view.nodes.length) {
  container.replaceChildren();
  if (!view.nodes.length) {
    container.append(element("p", "No steps matched in this trajectory.", "chart-empty"));
    return;
  }
  const viewport = element("div", null, "timeline-viewport");
  const layout = element("div", null, "timeline-layout");
  layout.style.gridTemplateColumns = "repeat(" + columns + ", 124px)";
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
    if (colors.has(group.outcome)) button.style.setProperty("--tone", colors.get(group.outcome));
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
    if (colors.has(step.outcome)) button.style.setProperty("--tone", colors.get(step.outcome));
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
  return viewport;
}

function timelineLabel(item) {
  return item.outcome ? item.label + " · " + item.outcome : item.label;
}

function timelineColors(views) {
  const values = new Set();
  for (const view of views) {
    for (const {outcome} of [...view.nodes, ...view.groups]) {
      if (outcome?.trim() && outcome.toLowerCase() !== "unknown" && timelineTone(outcome) === "neutral") {
        values.add(outcome);
      }
    }
  }
  const lightness = themeColors(70, 36);
  return new Map([...values].sort().map((value, index) => {
    const hue = (210 + index * 137.5) % 360;
    return [value, `hsl(${hue} 58% ${lightness}%)`];
  }));
}

function timelineTone(outcome, kind) {
  switch (outcome?.toLowerCase()) {
    case "pass": case "passed": case "success": return "passed";
    case "fail": case "failed": case "error": return "failed";
    default: return kind === "EDIT" ? "edit" : "neutral";
  }
}

function renderTransitionGraph(container, view, inspect) {
  const svg = visualizationSvg;
  const number = new Intl.NumberFormat();
  const percent = new Intl.NumberFormat(undefined, {style: "percent", maximumFractionDigits: 1});
  const quantity = (n, single, plural = single + "s") => number.format(n) + " " + (n === 1 ? single : plural);
  const summary = [
    quantity(view.trajectories, "trajectory", "trajectories"),
    quantity(view.tasks, "task"),
    quantity(view.edges.length, "transition type")
  ];
  if (view.missing) summary.push(quantity(view.missing, "step") + " with no " + view.key);
  container.replaceChildren(element("p", summary.join(" · "), "chart-summary"));
  if (!view.nodes.length) {
    container.append(element("p", "No steps to display in this scope.", "chart-empty"));
    return;
  }

  const details = element("section", null, "chart-evidence");
  details.setAttribute("aria-label", "Transition graph evidence");
  details.setAttribute("aria-live", "polite");
  const plot = element("div", null, "graph-viewport");
  const graphic = svg("svg", {viewBox: "0 0 720 500", role: "group", "aria-label": "Directed transition graph"});
  const arrow = svg("marker", {id: "transition-arrow", viewBox: "0 0 10 10", refX: 10, refY: 5,
    markerWidth: 10, markerHeight: 10, markerUnits: "userSpaceOnUse", orient: "auto"});
  arrow.append(svg("path", {d: "M 0 0 L 10 5 L 0 10 Z", fill: themeColors("#aab9cd", "#7d8ea6")}));
  const defs = svg("defs", {});
  defs.append(arrow);
  graphic.append(defs);
  plot.append(graphic);
  container.append(plot, details);

  const list = element("details", null, "graph-index");
  const index = element("ul");
  list.append(element("summary", "Transitions (" + view.edges.length + ")"), index);
  if (view.edges.length) container.append(list);

  const positions = new Map();
  const maximum = view.nodes.reduce((max, node) => Math.max(max, node.count), 1);
  const largestEdge = view.edges.reduce((max, edge) => Math.max(max, edge.count), 1);
  const colors = themeColors(
    {SEARCH: "#91a6c2", READ: "#92b2c7", EDIT: "#7cacfa", TEST: "#ba9cf3", SUBMIT: "#76c89c"},
    {SEARCH: "#5f7591", READ: "#4f7f96", EDIT: "#2f6fd0", TEST: "#7b4fc0", SUBMIT: "#2f8a5b"}
  );
  const secondary = themeColors(
    ["#e2ae75", "#88b8a9", "#d490ae", "#a8b9de"],
    ["#b06a2c", "#3f8a78", "#b0527a", "#5d6fa8"]
  );
  const total = view.nodes.length;
  // Leave room outside the ring for self-loops, even as the set of categories grows.
  const scale = Math.max(1, total / 12);
  graphic.setAttribute("viewBox", `0 0 ${720 * scale} ${500 * scale}`);
  graphic.style.minWidth = Math.round(500 * scale) + "px";
  for (const [index, node] of view.nodes.entries()) {
    const angle = Math.PI + 2 * Math.PI * index / total;
    positions.set(node.id, {node, angle,
      x: scale * (360 + (total === 1 ? 0 : 220 * Math.cos(angle))),
      y: scale * (250 + (total === 1 ? 0 : 142 * Math.sin(angle))),
      radius: 24 + 20 * Math.sqrt(node.count / maximum)
    });
  }
  function evidenceButton(label, reference) {
    const button = element("button", label, "chart-link");
    button.type = "button";
    button.title = reference.fragment;
    button.addEventListener("click", () => inspect(reference));
    return button;
  }

  function showEvidence(title, description, rows) {
    const runs = new Map();
    for (const row of rows) {
      if (!runs.has(row[0].trajectory)) runs.set(row[0].trajectory, []);
      runs.get(row[0].trajectory).push(row);
    }
    details.replaceChildren(element("strong", title), element("p", description));
    for (const [run, entries] of runs) {
      const group = element("details");
      group.open = runs.size === 1;
      group.append(element("summary", run + " · " + entries.length));
      for (const [index, row] of entries.entries()) {
        const item = element("div", null, "graph-evidence-row");
        if (row.length === 1) item.append(evidenceButton("Step " + (index + 1), row[0]));
        else item.append(element("span", "Occurrence " + (index + 1)),
          evidenceButton("From step", row[0]), evidenceButton("To step", row[1]));
        group.append(item);
      }
      details.append(group);
    }
  }

  const marks = [];
  let activeMark;
  function updateSelection(mark, context = []) {
    activeMark = mark;
    for (const item of marks) {
      const active = item.mark === mark;
      item.mark.setAttribute("aria-pressed", String(active));
      item.shortcut?.setAttribute("aria-pressed", String(active));
      item.mark.classList.toggle("graph-muted", Boolean(mark) && !active && !item.context.some(id => context.includes(id)));
    }
  }

  function clearSelection() {
    if (!activeMark) return;
    const focusedMark = details.contains(document.activeElement) ? activeMark : undefined;
    updateSelection(undefined);
    details.replaceChildren();
    focusedMark?.focus({preventScroll: true});
  }

  plot.addEventListener("click", event => {
    if (event.target === graphic || event.target === plot) clearSelection();
  });
  for (const target of [plot, details, list]) {
    target.addEventListener("keydown", event => {
      if (event.key !== "Escape" || !activeMark) return;
      event.preventDefault();
      clearSelection();
    });
  }

  function attach(mark, title, context, select, shortcut) {
    mark.setAttribute("role", "button");
    mark.setAttribute("tabindex", "0");
    mark.setAttribute("aria-label", title);
    mark.setAttribute("aria-pressed", "false");
    shortcut?.setAttribute("aria-pressed", "false");
    mark.prepend(svg("title", {}, title));
    const activate = () => {
      if (activeMark === mark) {
        clearSelection();
        return;
      }
      updateSelection(mark, context);
      select();
    };
    mark.addEventListener("click", activate);
    mark.addEventListener("keydown", event => {
      if (event.key !== "Enter" && event.key !== " ") return;
      event.preventDefault();
      activate();
    });
    marks.push({mark, context, shortcut});
    return activate;
  }
  const directions = new Set(view.edges.map(edge => edge.from + " " + edge.to));
  for (const edge of view.edges) {
    const from = positions.get(edge.from);
    const to = positions.get(edge.to);
    const title = from.node.label + " → " + to.node.label;
    const description = quantity(edge.count, "occurrence") + " · " + percent.format(edge.probability)
      + " of " + number.format(edge.outgoing) + " outgoing transitions";
    const routed = transitionRoute(from, to, directions.has(edge.to + " " + edge.from));
    const mark = svg("g", {class: "graph-edge", "data-edge": edge.id});
    mark.append(svg("path", {d: routed.path, class: "graph-hit"}),
      svg("path", {d: routed.path, class: "graph-line", "stroke-width": 1.5 + 5 * Math.sqrt(edge.count / largestEdge),
        "marker-end": "url(#transition-arrow)"}),
      svg("text", {x: routed.x, y: routed.y, class: "graph-count", "text-anchor": "middle"}, number.format(edge.count)));
    const row = element("li");
    const button = element("button", title + " · " + number.format(edge.count) + " · "
      + percent.format(edge.probability), "chart-link");
    button.type = "button";
    const activate = attach(mark, title + " · " + description, [edge.from, edge.to],
      () => showEvidence(title, description, edge.occurrences.map(pair => [pair.from, pair.to])), button);
    graphic.append(mark);
    button.addEventListener("click", () => {
      activate();
      if (activeMark === mark) details.scrollIntoView({block: "nearest"});
    });
    row.append(button);
    index.append(row);
  }

  for (const [i, position] of [...positions.values()].entries()) {
    const {node, x, y, radius} = position;
    const mark = svg("g", {class: "graph-node", "data-node": node.id});
    mark.style.setProperty("--node", Object.hasOwn(colors, node.label)
      ? colors[node.label] : secondary[i % secondary.length]);
    const length = Math.floor(radius / 3.8);
    const label = node.label.length > length ? node.label.slice(0, length - 1) + "…" : node.label;
    mark.append(svg("circle", {cx: x, cy: y, r: radius}),
      svg("text", {x, y: y - 2, "text-anchor": "middle"}, label),
      svg("text", {x, y: y + 14, "text-anchor": "middle", class: "graph-node-count"}, number.format(node.count)));
    const description = quantity(node.count, "visit");
    attach(mark, node.label + " · " + description, [node.id],
      () => showEvidence(node.label, description, node.evidence.map(reference => [reference])));
    graphic.append(mark);
  }
}

function transitionRoute(from, to, reciprocal) {
  if (from === to) {
    const point = (angle, radius) => [from.x + Math.cos(angle) * radius, from.y + Math.sin(angle) * radius];
    const start = point(from.angle - 0.7, from.radius + 2);
    const end = point(from.angle + 0.7, from.radius + 3);
    const side = from.radius + 57;
    const a = point(from.angle - 0.55, side);
    const b = point(from.angle + 0.55, side);
    const [x, y] = point(from.angle, from.radius + 41);
    return {path: `M ${start.join(" ")} C ${a.join(" ")} ${b.join(" ")} ${end.join(" ")}`, x, y};
  }
  const dx = to.x - from.x, dy = to.y - from.y;
  const length = Math.hypot(dx, dy);
  const mx = (from.x + to.x) / 2, my = (from.y + to.y) / 2;
  const offset = reciprocal ? Math.min(64, length * 0.32) : 0;
  const cx = mx - dy / length * offset, cy = my + dx / length * offset;
  const f = (from.radius + 2) / Math.hypot(cx - from.x, cy - from.y);
  const t = (to.radius + 3) / Math.hypot(cx - to.x, cy - to.y);
  const x1 = from.x + (cx - from.x) * f, y1 = from.y + (cy - from.y) * f;
  const x2 = to.x + (cx - to.x) * t, y2 = to.y + (cy - to.y) * t;
  return {path: `M ${x1} ${y1} Q ${cx} ${cy} ${x2} ${y2}`,
    x: (x1 + 2 * cx + x2) / 4 - dy / length * 9,
    y: (y1 + 2 * cy + y2) / 4 + dx / length * 9 + 4};
}

function renderPointChart(container, view, inspect) {
  const svg = visualizationSvg;
  const number = new Intl.NumberFormat(undefined, {maximumSignificantDigits: 6});
  const format = value => value !== 0 && (Math.abs(value) >= 1e6 || Math.abs(value) < 1e-3)
    ? value.toExponential(3) : number.format(value);
  const summary = element("p", view.groups.map(group => {
    const runs = group.trajectories + (group.trajectories === 1 ? " trajectory" : " trajectories");
    const missing = group.missing ? " · " + group.missing + " steps missing axis values" : "";
    return seriesName(group.name) + " · " + runs + missing;
  }).join(" / "), "chart-summary");
  const plot = element("div", null, "chart-plot");
  const legend = element("div", null, "chart-legend");
  const evidence = element("section", null, "chart-evidence");
  evidence.setAttribute("aria-label", "Point evidence");
  evidence.setAttribute("aria-live", "polite");
  const values = element("details", null, "chart-values");
  const table = element("table");
  const headings = table.createTHead().insertRow();
  for (const label of ["Trajectory", view.axes.x.label, view.axes.y.label, "Evidence"]) {
    const header = element("th", label);
    header.scope = "col";
    headings.append(header);
  }
  const body = table.createTBody();
  values.append(element("summary", "Chart values"), table);
  container.replaceChildren(summary, plot, legend, evidence, values);

  const tooltip = element("output", null, "chart-tooltip");
  const enabled = new Set(view.groups.map(group => group.name));
  const colors = new Map(view.groups.map((group, index) => [group.name, seriesColor(group.name, index)]));
  const width = 640, height = 360, left = 92, right = 615, top = 22, bottom = 295;
  const horizontal = pointAxis(view.points, "x", left, right);
  const vertical = pointAxis(view.points, "y", bottom, top);
  const line = view.chart === "line";
  let selected;

  function describe(point) {
    return [seriesName(point.group) + " · " + point.evidence.trajectory,
      view.axes.x.label + " " + format(point.x), view.axes.y.label + " " + format(point.y)];
  }

  function select(point, mark) {
    selected?.setAttribute("aria-pressed", "false");
    selected = mark;
    selected?.setAttribute("aria-pressed", "true");
    const button = element("button", "Open model evidence", "chart-link");
    button.type = "button";
    button.addEventListener("click", () => inspect(point.evidence));
    const [name, x, y] = describe(point);
    evidence.replaceChildren(element("strong", name), element("p", x + " · " + y), button);
    evidence.scrollIntoView({block: "nearest"});
  }

  function draw() {
    plot.replaceChildren();
    body.replaceChildren();
    evidence.replaceChildren();
    tooltip.hidden = true;
    selected = undefined;
    const points = view.points.filter(point => enabled.has(point.group));
    if (!points.length) {
      plot.append(element("p", view.points.length ? "No observations for the visible series."
        : "No steps have both numeric axis values in this scope.", "chart-empty"));
      return;
    }
    const graphic = svg("svg", {viewBox: `0 0 ${width} ${height}`, role: "group",
      "aria-label": view.title + " " + view.chart});
    graphic.style.minWidth = "500px";
    for (const tick of vertical.ticks) {
      graphic.append(svg("line", {x1: left, x2: right, y1: tick.at, y2: tick.at, class: "chart-grid"}),
        svg("text", {x: left - 10, y: tick.at + 4, "text-anchor": "end", class: "chart-tick"}, format(tick.value)));
    }
    for (const tick of horizontal.ticks) {
      graphic.append(svg("line", {x1: tick.at, x2: tick.at, y1: top, y2: bottom, class: "chart-grid"}),
        svg("text", {x: tick.at, y: bottom + 22, "text-anchor": "middle", class: "chart-tick"}, format(tick.value)));
    }
    const middle = (top + bottom) / 2;
    graphic.append(svg("text", {x: 18, y: middle, transform: `rotate(-90 18 ${middle})`,
      "text-anchor": "middle", class: "chart-axis"}, view.axes.y.label),
    svg("text", {x: (left + right) / 2, y: height - 13, "text-anchor": "middle", class: "chart-axis"}, view.axes.x.label));

    if (line) {
      const byTrajectory = new Map();
      for (const point of points) {
        const run = point.evidence.trajectory;
        const path = byTrajectory.get(run) ?? {group: point.group, last: -2, commands: []};
        const command = path.last + 1 === point.order ? "L" : "M";
        path.commands.push(command + horizontal.place(point.x) + " " + vertical.place(point.y));
        path.last = point.order;
        byTrajectory.set(run, path);
      }
      for (const path of byTrajectory.values()) {
        graphic.append(svg("path", {d: path.commands.join(" "), stroke: colors.get(path.group),
          "stroke-width": 2, "stroke-opacity": 0.78, fill: "none", class: "point-line", "aria-hidden": "true"}));
      }
    }

    for (const point of points) {
      const mark = svg("circle", {cx: horizontal.place(point.x), cy: vertical.place(point.y), r: line ? 3 : 5,
        fill: colors.get(point.group), tabindex: "0", role: "button", "aria-pressed": "false",
        "aria-label": describe(point).join(". "), class: "chart-mark point-mark"});
      const showHint = () => {
        tooltip.replaceChildren(...describe(point).map(text => element("span", text)));
        tooltip.hidden = false;
        const bounds = mark.getBoundingClientRect(), parent = plot.getBoundingClientRect();
        tooltip.style.left = Math.max(4, Math.min(plot.clientWidth - tooltip.offsetWidth - 4,
          bounds.left - parent.left + bounds.width)) + plot.scrollLeft + "px";
        tooltip.style.top = Math.max(4, bounds.top - parent.top - tooltip.offsetHeight - 7) + "px";
      };
      mark.addEventListener("pointerenter", showHint);
      mark.addEventListener("focus", showHint);
      mark.addEventListener("pointerleave", () => { if (document.activeElement !== mark) tooltip.hidden = true; });
      mark.addEventListener("blur", () => { tooltip.hidden = true; });
      mark.addEventListener("click", () => select(point, mark));
      mark.addEventListener("keydown", event => {
        if (event.key !== "Enter" && event.key !== " ") return;
        event.preventDefault();
        select(point, mark);
      });
      graphic.append(mark);
      const row = body.insertRow();
      for (const value of [point.evidence.trajectory, format(point.x), format(point.y)]) row.insertCell().textContent = value;
      const button = element("button", "Open step", "chart-link");
      button.type = "button";
      button.addEventListener("click", () => inspect(point.evidence));
      row.insertCell().append(button);
    }
    plot.append(graphic, tooltip);
  }

  for (const group of view.groups) {
    const button = element("button", seriesName(group.name), "chart-series");
    button.type = "button";
    button.style.setProperty("--series", colors.get(group.name));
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

function pointAxis(points, key, start, end) {
  if (!points.length) return {ticks: [], place: () => (start + end) / 2};
  let min = points[0][key], max = min;
  for (const point of points) {
    min = Math.min(min, point[key]);
    max = Math.max(max, point[key]);
  }
  if (min === max) {
    const center = (start + end) / 2;
    return {ticks: [{at: center, value: min}], place: () => center};
  }
  const absolute = Math.max(Math.abs(min), Math.abs(max));
  const span = max / absolute - min / absolute;
  const place = value => start + (end - start) * ((value / absolute - min / absolute) / span);
  const ticks = Array.from({length: 5}, (_, i) => ({
    at: start + (end - start) * i / 4,
    value: min * (1 - i / 4) + max * (i / 4)
  }));
  return {ticks, place};
}
