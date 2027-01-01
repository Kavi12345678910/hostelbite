const byId = id => document.getElementById(id);
document.addEventListener('submit', event => {
    const message = event.submitter?.dataset.confirm || event.target.dataset.confirm;
    if (message && !window.confirm(message)) event.preventDefault();
});
document.querySelectorAll('[data-category]').forEach(button => button.addEventListener('click', () => {
    document.querySelectorAll('[data-category]').forEach(item => item.classList.toggle('on',item===button));
    document.querySelectorAll('[data-meal]').forEach(slot => {
        slot.hidden = button.dataset.category !== 'all' && button.dataset.category !== slot.dataset.meal;
    });
}));
if (byId('items')) {
    const preview = () => {
        const dishes = byId('items').value.split('\n').map(line => line.trim()).filter(Boolean);
        byId('preview').replaceChildren(...Array.from(new Set(dishes), dish => {
            const li = document.createElement('li');
            li.textContent = dish;
            return li;
        }));
    };
    preview();
    byId('items').addEventListener('input',preview);
}
byId('reveal')?.addEventListener('click', function () {
    const show = byId('password').type === 'password';
    byId('password').type = show ? 'text' : 'password';
    this.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
    this.firstElementChild.className = show ? 'bi bi-eye-slash' : 'bi bi-eye';
});
byId('help')?.addEventListener('click', () => byId('recovery').showModal());
byId('loginForm')?.addEventListener('submit', function () {
    const button = this.querySelector('[type=submit]');
    button.disabled = true;
    button.textContent = 'Signing in…';
});
window.addEventListener('pageshow', event => {
    if (event.persisted) location.reload();
});
byId('navToggle')?.addEventListener('click', function () {
    this.setAttribute('aria-expanded', byId('rail').classList.toggle('open'));
});
document.querySelector('nav .selected')?.setAttribute('aria-current','page');
document.addEventListener('keydown', event => {
    if (event.key==='Escape' && byId('rail')?.classList.contains('open')) {
        byId('rail').classList.remove('open');
        byId('navToggle').setAttribute('aria-expanded','false');
        byId('navToggle').focus();
    }
});
document.querySelectorAll('nav a').forEach(link => link.addEventListener('click', () => {
    document.querySelector('nav .selected')?.classList.remove('selected');
    document.querySelector('nav [aria-current]')?.removeAttribute('aria-current');
    link.setAttribute('aria-current','page');
    link.classList.add('selected');
    byId('rail').classList.remove('open');
    byId('navToggle').setAttribute('aria-expanded', 'false');
}));
if (byId('countdown')) {
    const timer = byId('countdown');
    function update() {
        const left = Math.max(0, Math.ceil((Number(timer.dataset.epoch) - Date.now()) / 1000));
        timer.textContent = left ? `Starts in ${Math.floor(left/3600)}h ${Math.floor(left/60)%60}m ${left%60}s` : 'Scheduled start reached';
    }
    update();
    setInterval(update, 1000);
}
if (document.querySelector('[data-live]')) {
    setInterval(() => {
        if (!document.hidden && !byId('rail').classList.contains('open') && document.activeElement === document.body) location.reload();
    }, 60000);
}
if (byId('trend')) {
    window.addEventListener('DOMContentLoaded', () => {
        const rows = Array.from(document.querySelectorAll('[data-day]'), el => el.dataset);
        const series = (label, key, color, axis) => ({
            label, data: rows.map(row => row[key] == null ? null : Number(row[key])),
            borderColor: color, backgroundColor: color, tension: .25, yAxisID: axis
        });
        new Chart(byId('trend'), {
            type: 'line',
            data: {
                labels: rows.map(row => row.day.slice(5)),
                datasets: [series('Selected','demand','#047857','y'), series('Collected','collected','#e58b09','y'),
                    series('Waste %','waste','#7761b9','percent')]
            },
            options: {
                maintainAspectRatio:false, animation:false,
                scales:{y:{beginAtZero:true,ticks:{precision:0}},percent:{position:'right',min:0,max:100,grid:{display:false}}},
                plugins:{legend:{position:'bottom',labels:{boxWidth:10}}}
            }
        });
    });
}
