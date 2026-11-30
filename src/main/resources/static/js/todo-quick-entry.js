(() => {
    const form = document.getElementById('quick-entry');
    if (!form) return;
    const input = document.getElementById('quick-title');
    const button = form.querySelector('button[type="submit"]');
    const error = document.getElementById('quick-error');
    const status = document.getElementById('quick-status');
    const body = document.getElementById('todo-list');
    const template = document.getElementById('quick-row-template');
    const csrfToken = document.querySelector('meta[name="csrf-token"]').content;
    const csrfHeader = document.querySelector('meta[name="csrf-header"]').content;
    const csrfParameter = document.querySelector('meta[name="csrf-parameter"]').content;
    let saving = false;

    function clearError() {
        error.textContent = '';
        error.hidden = true;
        input.removeAttribute('aria-invalid');
        status.textContent = '';
    }

    function showError(message) {
        error.textContent = message;
        error.hidden = false;
        input.setAttribute('aria-invalid', 'true');
    }

    function prependTodo(todo) {
        const row = template.content.firstElementChild.cloneNode(true);
        row.dataset.todoId = String(todo.id);
        row.querySelector('.todo-checkbox').value = String(todo.id);
        row.querySelector('[data-quick-title]').textContent = todo.title;
        row.querySelectorAll('a[href]').forEach((link) => {
            link.setAttribute('href', link.getAttribute('href').replace('__id__', String(todo.id)));
        });
        const duplicateForm = document.createElement('form');
        duplicateForm.id = 'duplicate-' + todo.id;
        duplicateForm.method = 'post';
        duplicateForm.action = row.querySelector('[data-quick-title]').getAttribute('href')
            .replace(/\/todos\//, '/todo/') + '/duplicate';
        const token = document.createElement('input');
        token.type = 'hidden';
        token.name = csrfParameter;
        token.value = csrfToken;
        duplicateForm.append(token);
        document.getElementById('bulk-form').before(duplicateForm);
        row.querySelector('[name="includeSubtasks"]').setAttribute('form', duplicateForm.id);
        row.querySelector('[data-quick-duplicate]').setAttribute('form', duplicateForm.id);
        body.prepend(row);
        document.getElementById('todo-table').hidden = false;
        document.getElementById('todo-empty')?.remove();
        if (body.dataset.reorderUrl) {
            body.querySelectorAll('tr').forEach((item) => {
                if (!item.querySelector('.todo-drag-handle')) {
                    const handle = row.querySelector('.todo-drag-handle').cloneNode(true);
                    item.querySelector('td:nth-child(2)').prepend(handle);
                }
            });
            document.getElementById('reorder-help').hidden = body.rows.length < 2;
        }
        row.addEventListener('animationend', () => row.classList.remove('todo-enter'), {once: true});
        document.dispatchEvent(new CustomEvent('todo:created'));
    }

    input.addEventListener('input', clearError);
    input.addEventListener('keydown', (event) => {
        if (event.key === 'Enter' && event.isComposing) event.preventDefault();
    });
    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (saving) return;
        clearError();
        saving = true;
        button.disabled = true;
        input.readOnly = true;
        form.setAttribute('aria-busy', 'true');
        let created = false;
        try {
            const response = await fetch(form.action, {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    'Content-Type': 'application/json',
                    Accept: 'application/json',
                    'X-Requested-With': 'XMLHttpRequest',
                    [csrfHeader]: csrfToken
                },
                body: JSON.stringify({
                    title: input.value.trim(),
                    category: form.dataset.category,
                    priority: 2,
                    completed: false
                })
            });
            if (response.status === 401 || response.status === 403 || response.redirected) {
                showError(form.dataset.expired);
                return;
            }
            const result = await response.json();
            if (!response.ok || !result.success) {
                const messages = Array.isArray(result.data) ? result.data.map((item) => item.message).filter(Boolean) : [];
                showError(messages.join(' ') || result.message || form.dataset.failed);
                return;
            }
            created = true;
            prependTodo(result.data);
            input.value = '';
            status.textContent = form.dataset.added;
        } catch (failure) {
            showError(created ? form.dataset.displayFailed : form.dataset.failed);
            if (created) input.value = '';
        } finally {
            saving = false;
            button.disabled = false;
            input.readOnly = false;
            form.removeAttribute('aria-busy');
            input.focus();
        }
    });
})();
