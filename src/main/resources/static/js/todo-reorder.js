const body = document.querySelector('[data-reorder-url]');
if (body) {
    const status = document.getElementById('reorder-status');
    let sourceRow = null;
    let saving = false;

    body.addEventListener('dragstart', event => {
        const handle = event.target.closest('[draggable="true"]');
        if (saving || !handle) {
            event.preventDefault();
            return;
        }
        sourceRow = handle.closest('tr');
        event.dataTransfer.effectAllowed = 'move';
        event.dataTransfer.setData('text/plain', sourceRow.dataset.todoId);
    });

    body.addEventListener('dragend', () => {
        sourceRow = null;
    });

    body.addEventListener('dragover', event => {
        if (sourceRow && !saving) {
            event.preventDefault();
            event.dataTransfer.dropEffect = 'move';
        }
    });

    body.addEventListener('drop', async event => {
        if (saving || !sourceRow) {
            return;
        }
        event.preventDefault();
        const target = event.target.closest('tr');
        if (!target || target === sourceRow) {
            return;
        }

        const original = Array.from(body.rows);
        const bounds = target.getBoundingClientRect();
        if (event.clientY < bounds.top + bounds.height / 2) {
            target.before(sourceRow);
        } else {
            target.after(sourceRow);
        }
        sourceRow = null;
        const reordered = Array.from(body.rows);
        if (reordered.every((row, index) => row === original[index])) {
            return;
        }

        saving = true;
        status.textContent = body.dataset.saving;
        try {
            const response = await fetch(body.dataset.reorderUrl, {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ ids: reordered.map(row => row.dataset.todoId) })
            });
            if (!response.ok || !(await response.json()).success) {
                status.textContent = response.status === 409 ? body.dataset.conflict : body.dataset.failed;
                body.append(...original);
                return;
            }
            status.textContent = body.dataset.saved;
        } catch (failure) {
            body.append(...original);
            status.textContent = body.dataset.failed;
        } finally {
            saving = false;
        }
    });
}
