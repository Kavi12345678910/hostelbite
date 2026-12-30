const planner = document.getElementById('selection');
const decisions = [...planner.querySelectorAll('.decision')];
const loadedAt = performance.now();
function updateChoices() {
    let changes = 0;
    for (const block of decisions) {
        const select = block.querySelector('select');
        const original = block.querySelector('[name=original]').value;
        const seconds = Math.ceil((Number(block.dataset.close)-Number(planner.dataset.time)-performance.now()+loadedAt)/1000);
        const remaining = block.querySelector('.remaining');
        if (seconds <= 0) {
            select.value = original;
            remaining.textContent = 'Selection closed';
        } else {
            const days = Math.floor(seconds/86400);
            remaining.textContent = `${days ? days+'d ' : ''}${Math.floor(seconds/3600)%24}h ${Math.floor(seconds/60)%60}m ${seconds%60}s left`;
        }
        for (const button of block.querySelectorAll('button')) {
            button.disabled = seconds <= 0;
            button.setAttribute('aria-pressed',String(select.value===button.value));
        }
        if (original!==select.value) changes++;
    }
    if (decisions.length) {
        planner.classList.toggle('dirty',changes>0);
        planner.querySelector('.saveBar button').disabled = !changes;
        document.getElementById('changeCount').textContent = changes ?
            `${changes} unsaved ${changes===1?'change':'changes'}` : 'No unsaved changes';
    }
}
for (const block of decisions) {
    const select = block.querySelector('select');
    select.hidden = true;
    const group = document.createElement('div');
    group.className = 'switches';
    for (const option of select.options) {
        if (option.value==='NONE') continue;
        const button = document.createElement('button');
        button.type = 'button';
        button.value = option.value;
        button.textContent = option.textContent;
        button.setAttribute('aria-label',`${option.textContent} ${select.getAttribute('aria-label')}`);
        button.addEventListener('click', () => {
            select.value = select.value===option.value ? block.querySelector('[name=original]').value : option.value;
            updateChoices();
        });
        group.append(button);
    }
    block.prepend(group);
}
updateChoices();
setInterval(updateChoices,1000);
