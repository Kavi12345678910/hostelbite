// Preserve filters and scroll position when students revise their choices.
async function syncRoster() {
    const target = document.querySelector('.rosterBody');
    if (!document.hidden && !target.contains(document.activeElement)) {
        try {
            const response = await fetch(location.href, {cache:'no-store'});
            if (!response.ok || response.redirected) {
                location.reload();
                return;
            }
            const html = new DOMParser().parseFromString(await response.text(),'text/html');
            const next = html.querySelector('.rosterBody');
            if (!next) throw new Error('No roster');
            target.replaceChildren(...next.children);
            document.getElementById('syncStatus').textContent = 'Up to date · Refreshes every 30 seconds';
        } catch {
            document.getElementById('syncStatus').textContent = 'Refresh failed. Retrying in 30 seconds.';
        }
    }
    setTimeout(syncRoster,30000);
}
setTimeout(syncRoster,30000);
