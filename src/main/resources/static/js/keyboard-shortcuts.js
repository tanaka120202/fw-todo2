(() => {
    const controls = document.getElementById('keyboard-shortcuts');
    if (!controls) return;
    const dialog = document.getElementById('shortcut-help');
    const definitions = document.getElementById('shortcut-definitions');
    const loadStatus = document.getElementById('shortcut-load-status');
    let returnFocus;
    let loaded = false;
    let loading = false;

    function initializeRows() {
        document.querySelectorAll('#todo-list tr[data-todo-id]').forEach((row) => {
            row.tabIndex = -1;
        });
    }

    async function loadHelp() {
        if (loaded || loading) return;
        loading = true;
        loadStatus.textContent = '';
        try {
            const response = await fetch(controls.dataset.apiUrl, {
                credentials: 'same-origin', headers: {Accept: 'application/json'}
            });
            if (!response.ok) throw new Error('Shortcut request failed');
            const items = await response.json();
            if (!Array.isArray(items) || !items.length || items.some((item) =>
                typeof item.key !== 'string' || typeof item.action !== 'string' || typeof item.description !== 'string')) {
                throw new Error('Invalid shortcut response');
            }
            const rows = items.map((item) => {
                const row = document.createElement('tr');
                row.dataset.key = item.key;
                row.dataset.action = item.action;
                const key = document.createElement('td');
                const label = document.createElement('kbd');
                label.textContent = item.key;
                key.append(label);
                const description = document.createElement('td');
                description.textContent = item.description;
                row.append(key, description);
                return row;
            });
            definitions.replaceChildren(...rows);
            loaded = true;
        } catch (failure) {
            loadStatus.textContent = controls.dataset.failed;
        } finally {
            loading = false;
        }
    }

    function openHelp() {
        if (dialog.open) return;
        returnFocus = document.activeElement;
        dialog.showModal();
        loadHelp();
    }

    function moveRow(direction) {
        const rows = Array.from(document.querySelectorAll('#todo-list tr[data-todo-id]'));
        if (!rows.length) return;
        const current = document.activeElement.closest('#todo-list tr[data-todo-id]');
        const index = rows.indexOf(current);
        const next = index < 0 ? (direction > 0 ? 0 : rows.length - 1)
            : Math.max(0, Math.min(rows.length - 1, index + direction));
        rows[next].focus({preventScroll: true});
        rows[next].scrollIntoView({block: 'nearest'});
    }

    const actions = {
        new() { window.location.assign(controls.dataset.newUrl); },
        save() {
            const button = document.querySelector('[data-shortcut-save]');
            if (button && !button.disabled) button.form.requestSubmit(button);
        },
        search() {
            const input = document.getElementById('keyword');
            if (input) {
                input.focus();
                input.select();
            } else {
                window.location.assign(controls.dataset.searchUrl);
            }
        },
        next() { moveRow(1); },
        previous() { moveRow(-1); },
        details() {
            const row = document.activeElement;
            if (row.matches('#todo-list tr[data-todo-id]')) {
                const link = row.querySelector('td:nth-child(2) a[href]');
                if (link) window.location.assign(link.href);
            }
        },
        help: openHelp
    };

    document.addEventListener('keydown', (event) => {
        if (event.isComposing || event.keyCode === 229 || event.defaultPrevented) return;
        if (event.key === 'Escape') {
            if (dialog.open) {
                event.preventDefault();
                dialog.close();
            } else if (document.activeElement.matches('input, textarea, select, [contenteditable], [role="textbox"]')) {
                event.preventDefault();
                document.activeElement.blur();
            }
            return;
        }
        if (dialog.open || event.altKey || event.metaKey) return;
        const target = event.target;
        if (target.closest('input, textarea, select, [contenteditable]:not([contenteditable="false"]), [role="textbox"]')
            || target.isContentEditable) return;
        if (event.shiftKey && event.key !== '?') return;
        const key = event.ctrlKey ? 'Ctrl+' + event.key.toUpperCase() : event.key;
        const definition = Array.from(definitions.children).find((row) => row.dataset.key === key);
        if (!definition || !actions[definition.dataset.action]) return;
        const action = definition.dataset.action;
        if (event.repeat && action !== 'next' && action !== 'previous') return;
        if (action === 'details' && !target.matches('#todo-list tr[data-todo-id]')) return;
        if ((action === 'next' || action === 'previous')
            && !document.querySelector('#todo-list tr[data-todo-id]')) return;
        if ((action === 'next' || action === 'previous') && target.closest('button, a, [role="button"]')
            && !target.closest('#todo-list')) return;
        event.preventDefault();
        actions[action]();
    });

    document.getElementById('shortcut-help-open').addEventListener('click', openHelp);
    document.getElementById('shortcut-help-close').addEventListener('click', () => dialog.close());
    dialog.addEventListener('close', () => {
        if (returnFocus?.isConnected) returnFocus.focus({preventScroll: true});
    });
    initializeRows();
    document.addEventListener('todo:created', initializeRows);
    if (new URL(window.location.href).searchParams.get('focus') === 'search') {
        document.getElementById('keyword')?.focus();
    }
})();
