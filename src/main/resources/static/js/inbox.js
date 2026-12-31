(() => {
    const badge=document.getElementById('unreadBadge');
    if (!badge) return;
    const inbox=document.getElementById('inbox');
    let active=Date.now();
    function show(count) {
        badge.textContent=count>99?'99+':String(count);
        badge.hidden=count===0;
        document.getElementById('navToggle').classList.toggle('hasUnread',count>0);
        if (inbox) document.getElementById('inboxChanged').hidden=count===Number(inbox.dataset.count);
    }
    async function update() {
        if (document.hidden || Date.now()-active>120000) return;
        try {
            const result=await fetch('/notifications/unread',{cache:'no-store'});
            if (result.ok && !result.redirected) show(await result.json());
        } catch { /* Keep the last count during a network interruption. */ }
    }
    if (inbox) show(Number(inbox.dataset.count));
    else update();
    for (const event of ['pointerdown','keydown','scroll']) {
        window.addEventListener(event,()=>{ active=Date.now(); },{passive:true});
    }
    document.addEventListener('visibilitychange',()=>{ if (!document.hidden) { active=Date.now(); update(); } });
    setInterval(update,30000);
})();
