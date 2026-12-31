(() => {
    const form=document.getElementById('pushSettings');
    const status=document.getElementById('pushStatus');
    const key='hostelbite-push-token';
    const token=()=>localStorage.getItem(key);
    const {vapidKey,...config}=form.dataset;
    if (!window.isSecureContext || !window.firebase || !firebase.messaging.isSupported()) {
        status.textContent='Push needs a supported browser on HTTPS or localhost. Your inbox still works.';
        form.querySelectorAll('button').forEach(b=>b.disabled=true);
        return;
    }
    firebase.initializeApp(config);
    const messaging=firebase.messaging();
    form.addEventListener('submit',async event=>{
        event.preventDefault();
        const enabled=event.submitter.value==='on';
        const buttons=form.querySelectorAll('button');
        buttons.forEach(b=>b.disabled=true);
        try {
            let value=token();
            if (enabled) {
                if (await Notification.requestPermission()!=='granted') {
                    status.textContent='Push permission denied. Check your browser’s site settings.';
                    return;
                }
                const registration=await navigator.serviceWorker.register('/firebase-messaging-sw.js');
                value=await messaging.getToken({vapidKey,serviceWorkerRegistration:registration});
            }
            if (!value) {
                status.textContent='Push is off on this browser.';
                return;
            }
            const body=new FormData(form);
            body.set('token',value);
            body.set('enabled',String(enabled));
            const res=await fetch(form.action,{method:'POST',body});
            if (res.status!==204) throw new Error();
            if (enabled) localStorage.setItem(key,value);
            else {
                localStorage.removeItem(key);
                const registration=await navigator.serviceWorker.getRegistration('/');
                if (registration) {
                    const subscription=await registration.pushManager.getSubscription();
                    if (subscription) await subscription.unsubscribe();
                }
            }
            status.textContent=enabled?'Push enabled for this browser.':'Push disabled for this browser.';
        } catch {
            status.textContent='Could not change push settings. Check the connection and try again.';
        } finally {
            buttons.forEach(b=>b.disabled=false);
        }
    });
})();
