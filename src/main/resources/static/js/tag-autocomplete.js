document.querySelectorAll('.tag-editor').forEach((editor) => {
    const input = editor.querySelector('[role="combobox"]');
    const chips = editor.querySelector('.tag-chips');
    const suggestions = editor.querySelector('[role="listbox"]');
    const status = editor.querySelector('[role="status"]');
    let timer;
    let request;
    let revision = 0;
    let activeIndex = -1;

    function closeSuggestions() {
        clearTimeout(timer);
        request?.abort();
        revision += 1;
        suggestions.replaceChildren();
        suggestions.hidden = true;
        input.setAttribute('aria-expanded', 'false');
        input.removeAttribute('aria-activedescendant');
        activeIndex = -1;
    }

    function selectedNames() {
        return Array.from(chips.querySelectorAll('input')).map((item) => item.value.toLocaleLowerCase());
    }

    function addTag(name) {
        const value = name.trim();
        if (!value || value.length > 100) return;
        if (!selectedNames().includes(value.toLocaleLowerCase())) {
            const chip = document.createElement('span');
            chip.className = 'tag-chip';
            const label = document.createElement('span');
            label.textContent = value;
            const hidden = document.createElement('input');
            hidden.type = 'hidden';
            hidden.name = 'tagNames';
            hidden.value = value;
            const remove = document.createElement('button');
            remove.type = 'button';
            remove.className = 'tag-remove';
            remove.textContent = '×';
            remove.setAttribute('aria-label', editor.dataset.remove + ' ' + value);
            chip.append(label, hidden, remove);
            chips.append(chip);
        }
        input.value = '';
        status.textContent = '';
        closeSuggestions();
        input.focus();
    }

    async function search(query, currentRevision) {
        request = new AbortController();
        try {
            const url = new URL(editor.dataset.searchUrl, window.location.href);
            url.searchParams.set('q', query);
            const response = await fetch(url, {
                signal: request.signal,
                headers: {Accept: 'application/json'},
                credentials: 'same-origin'
            });
            if (!response.ok || !response.headers.get('content-type')?.includes('application/json')) {
                throw new Error('Tag search failed');
            }
            const tags = await response.json();
            if (!Array.isArray(tags)) throw new Error('Invalid tag response');
            if (currentRevision !== revision) return;
            const selected = selectedNames();
            const matches = tags.filter((tag) => typeof tag.name === 'string'
                && !selected.includes(tag.name.toLocaleLowerCase()));
            suggestions.replaceChildren();
            matches.forEach((tag, index) => {
                const option = document.createElement('li');
                option.id = 'tag-option-' + index;
                option.setAttribute('role', 'option');
                option.setAttribute('aria-selected', 'false');
                option.textContent = tag.name;
                option.addEventListener('mousedown', (event) => event.preventDefault());
                option.addEventListener('click', () => addTag(tag.name));
                suggestions.append(option);
            });
            suggestions.hidden = matches.length === 0;
            input.setAttribute('aria-expanded', String(matches.length > 0));
            status.textContent = matches.length === 0 ? editor.dataset.empty : '';
        } catch (error) {
            if (error.name !== 'AbortError' && currentRevision === revision) {
                closeSuggestions();
                status.textContent = editor.dataset.failed;
            }
        }
    }

    function scheduleSearch() {
        closeSuggestions();
        status.textContent = '';
        const query = input.value.trim();
        if (query) {
            const currentRevision = revision;
            timer = setTimeout(() => search(query, currentRevision), 300);
        }
    }

    input.addEventListener('input', (event) => {
        if (event.isComposing) closeSuggestions();
        else scheduleSearch();
    });
    input.addEventListener('compositionend', scheduleSearch);
    input.addEventListener('focus', scheduleSearch);
    input.addEventListener('blur', closeSuggestions);
    input.addEventListener('keydown', (event) => {
        if (event.isComposing) return;
        const options = Array.from(suggestions.children);
        if ((event.key === 'ArrowDown' || event.key === 'ArrowUp') && options.length) {
            event.preventDefault();
            const direction = event.key === 'ArrowDown' ? 1 : -1;
            if (activeIndex < 0) {
                activeIndex = direction > 0 ? 0 : options.length - 1;
            } else {
                activeIndex = (activeIndex + direction + options.length) % options.length;
            }
            options.forEach((option, index) => option.setAttribute('aria-selected', String(index === activeIndex)));
            input.setAttribute('aria-activedescendant', options[activeIndex].id);
        } else if (event.key === 'Enter') {
            event.preventDefault();
            addTag(activeIndex >= 0 ? options[activeIndex].textContent : input.value);
        } else if (event.key === 'Escape') {
            closeSuggestions();
        }
    });
    editor.querySelector('.tag-add').addEventListener('click', () => addTag(input.value));
    chips.addEventListener('click', (event) => {
        const remove = event.target.closest('.tag-remove');
        if (remove) {
            remove.closest('.tag-chip').remove();
            input.focus();
        }
    });
});
