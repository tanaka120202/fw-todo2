(() => {
    const panel = document.getElementById('task-dependencies');
    if (!panel) return;
    const form = document.getElementById('dependency-form');
    const select = document.getElementById('dependency-select');
    const add = document.getElementById('dependency-add');
    const remove = document.getElementById('dependency-remove');
    const list = document.getElementById('dependency-list');
    const status = document.getElementById('dependency-status');
    const svg = document.getElementById('dependency-graph');
    const csrfToken = document.querySelector('meta[name="csrf-token"]').content;
    const csrfHeader = document.querySelector('meta[name="csrf-header"]').content;
    let busy = false;

    function updateButtons() {
        const existing = select.selectedOptions[0]?.dataset.existing === 'true';
        add.disabled = busy || !select.value || existing;
        remove.disabled = busy || !select.value || !existing;
    }

    function setBusy(value) {
        busy = value;
        select.disabled = value;
        panel.querySelectorAll('button').forEach(button => { button.disabled = value; });
        updateButtons();
        panel.setAttribute('aria-busy', String(value));
    }

    function element(name, attributes = {}, text) {
        const node = document.createElementNS('http://www.w3.org/2000/svg', name);
        Object.entries(attributes).forEach(([key, value]) => node.setAttribute(key, String(value)));
        if (text !== undefined) node.textContent = text;
        return node;
    }

    function drawGraph(graph) {
        svg.replaceChildren();
        const next = new Map(graph.nodes.map(node => [node.id, []]));
        const incoming = new Map(graph.nodes.map(node => [node.id, 0]));
        const levels = new Map(graph.nodes.map(node => [node.id, 0]));
        graph.edges.forEach(edge => {
            next.get(edge.prerequisiteId).push(edge.taskId);
            incoming.set(edge.taskId, incoming.get(edge.taskId) + 1);
        });
        const queue = graph.nodes.filter(node => incoming.get(node.id) === 0).map(node => node.id);
        for (let index = 0; index < queue.length; index++) {
            const id = queue[index];
            next.get(id).forEach(target => {
                levels.set(target, Math.max(levels.get(target), levels.get(id) + 1));
                incoming.set(target, incoming.get(target) - 1);
                if (incoming.get(target) === 0) queue.push(target);
            });
        }
        const rows = new Map();
        const positions = new Map();
        graph.nodes.forEach(node => {
            const level = levels.get(node.id);
            const row = rows.get(level) || 0;
            positions.set(node.id, {x: 30 + level * 280, y: 30 + row * 110});
            rows.set(level, row + 1);
        });
        const width = Math.max(320, (Math.max(0, ...levels.values()) + 1) * 280 + 30);
        const height = Math.max(140, Math.max(0, ...rows.values()) * 110 + 30);
        svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
        svg.setAttribute('width', width);
        svg.setAttribute('height', height);
        const defs = element('defs');
        const arrow = element('marker', {id: 'dependency-arrow', viewBox: '0 0 10 10', refX: 9, refY: 5,
            markerWidth: 7, markerHeight: 7, orient: 'auto'});
        arrow.append(element('path', {d: 'M 0 0 L 10 5 L 0 10 z', fill: '#64748b'}));
        defs.append(arrow);
        svg.append(defs);
        graph.edges.forEach(edge => {
            const from = positions.get(edge.prerequisiteId);
            const to = positions.get(edge.taskId);
            svg.append(element('path', {
                d: `M ${from.x + 220} ${from.y + 34} C ${from.x + 250} ${from.y + 34}, ${to.x - 30} ${to.y + 34}, ${to.x - 5} ${to.y + 34}`,
                fill: 'none', stroke: '#64748b', 'stroke-width': 2, 'marker-end': 'url(#dependency-arrow)'
            }));
        });
        graph.nodes.forEach(node => {
            const position = positions.get(node.id);
            const group = element(node.accessible ? 'a' : 'g', node.accessible
                ? {href: panel.dataset.taskBase + node.id} : {});
            const title = node.accessible ? node.title : panel.dataset.private;
            group.append(element('title', {}, title));
            group.append(element('rect', {x: position.x, y: position.y, width: 220, height: 68, rx: 8,
                fill: node.completed ? '#dcfce7' : '#f1f5f9', stroke: node.id === graph.taskId ? '#2563eb' : '#94a3b8',
                'stroke-width': node.id === graph.taskId ? 3 : 1}));
            const characters = Array.from(title);
            const label = characters.length > 12 ? characters.slice(0, 12).join('') + '…' : title;
            group.append(element('text', {x: position.x + 12, y: position.y + 27, fill: '#1e293b'}, label));
            group.append(element('text', {x: position.x + 12, y: position.y + 51, fill: '#475569', 'font-size': 12},
                node.accessible ? (node.completed ? panel.dataset.complete : panel.dataset.incomplete) : ''));
            svg.append(group);
        });
    }

    function render(graph) {
        document.getElementById('dependency-blocked').hidden = !graph.blocked;
        select.replaceChildren();
        const placeholder = document.createElement('option');
        placeholder.value = '';
        placeholder.textContent = panel.dataset.placeholder;
        select.append(placeholder);
        [[graph.candidates, panel.dataset.candidates, false], [graph.prerequisites, panel.dataset.existing, true]].forEach(([nodes, label, existing]) => {
            if (!nodes.length) return;
            const group = document.createElement('optgroup');
            group.label = label;
            nodes.forEach(node => {
                const option = document.createElement('option');
                option.value = String(node.id);
                option.dataset.existing = String(existing);
                option.textContent = (node.accessible ? node.title : panel.dataset.private) + ' (#' + node.id + ')';
                group.append(option);
            });
            select.append(group);
        });
        list.replaceChildren();
        if (!graph.prerequisites.length) {
            const empty = document.createElement('li');
            empty.textContent = panel.dataset.empty;
            list.append(empty);
        }
        graph.prerequisites.forEach(node => {
            const item = document.createElement('li');
            const title = document.createElement(node.accessible ? 'a' : 'span');
            title.textContent = node.accessible ? node.title : panel.dataset.private;
            if (node.accessible) {
                title.href = panel.dataset.taskBase + node.id;
                title.className = 'link';
            }
            const state = document.createElement('span');
            state.textContent = node.accessible ? (node.completed ? panel.dataset.complete : panel.dataset.incomplete) : '';
            item.append(title, state);
            list.append(item);
        });
        drawGraph(graph);
    }

    async function request(url, method = 'GET', body) {
        const response = await fetch(url, {
            method, credentials: 'same-origin',
            headers: {Accept: 'application/json', 'Content-Type': 'application/json',
                'X-Requested-With': 'XMLHttpRequest', [csrfHeader]: csrfToken},
            body: body === undefined ? undefined : JSON.stringify(body)
        });
        if (response.status === 204) return;
        const result = await response.json();
        if (!response.ok || !result.success) {
            const failure = new Error(result.message || panel.dataset.failed);
            failure.userMessage = true;
            throw failure;
        }
        return result.data;
    }

    async function update(method, prerequisiteId) {
        if (busy) return;
        setBusy(true);
        status.classList.remove('error');
        status.textContent = panel.dataset.loading;
        try {
            if (method === 'DELETE') {
                await request(panel.dataset.url + '/' + prerequisiteId, 'DELETE');
                render(await request(panel.dataset.url));
            } else if (method === 'POST') {
                render(await request(panel.dataset.url, 'POST', {prerequisiteId}));
            } else {
                render(await request(panel.dataset.url));
            }
            status.textContent = method === 'GET' ? '' : panel.dataset.updated;
        } catch (failure) {
            status.textContent = failure.userMessage ? failure.message : panel.dataset.failed;
            status.classList.add('error');
        } finally {
            setBusy(false);
        }
    }

    select.addEventListener('change', updateButtons);
    form.addEventListener('submit', event => {
        event.preventDefault();
        if (!add.disabled) update('POST', Number(select.value));
    });
    remove.addEventListener('click', () => {
        if (!remove.disabled) update('DELETE', select.value);
    });
    update('GET');
})();
