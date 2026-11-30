document.querySelectorAll('.smart-date').forEach((editor) => {
    const input = editor.querySelector('[name="dueDateText"]');
    const date = editor.querySelector('[name="dueDate"]');
    const preview = editor.querySelector('[role="status"]');
    let timer;
    let request;
    let revision = 0;

    function cancel() {
        clearTimeout(timer);
        request?.abort();
        revision += 1;
        preview.textContent = '';
        preview.classList.remove('error');
        input.removeAttribute('aria-invalid');
    }

    async function parse(text, currentRevision) {
        request = new AbortController();
        try {
            const url = new URL(editor.dataset.parseUrl, window.location.href);
            url.searchParams.set('input', text);
            const response = await fetch(url, {
                signal: request.signal, credentials: 'same-origin', headers: {Accept: 'application/json'}
            });
            const result = await response.json();
            if (currentRevision !== revision) return;
            if (!response.ok || !result.success || !/^\d{4}-\d{2}-\d{2}$/.test(result.data?.date)) {
                preview.textContent = result.message || editor.dataset.failed;
                preview.classList.add('error');
                input.setAttribute('aria-invalid', 'true');
                return;
            }
            date.value = result.data.date;
            preview.textContent = editor.dataset.preview.replace('{0}', result.data.date);
        } catch (failure) {
            if (failure.name !== 'AbortError' && currentRevision === revision) {
                preview.textContent = editor.dataset.failed;
                preview.classList.add('error');
            }
        }
    }

    function schedule() {
        cancel();
        date.value = '';
        const text = input.value.trim();
        if (!text) return;
        preview.textContent = editor.dataset.pending;
        const currentRevision = revision;
        timer = setTimeout(() => parse(text, currentRevision), 300);
    }

    input.addEventListener('input', (event) => {
        if (event.isComposing) {
            cancel();
            date.value = '';
        } else {
            schedule();
        }
    });
    input.addEventListener('compositionend', schedule);
    date.addEventListener('input', () => {
        cancel();
        input.value = '';
    });
    if (input.value.trim()) schedule();
});
