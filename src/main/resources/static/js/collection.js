(() => {
    const current = document.querySelector('#window');
    if (!current) return;
    const session = current.dataset.session;
    const staff = !!document.querySelector('.qrSettings');
    // Refresh collections without dismissing a displayed counter code or an in-progress form.
    async function sync() {
        if (document.hidden) return;
        try {
            const res = await fetch(`${location.pathname}?session=${session}`,{cache:'no-store'});
            if (res.redirected) return location.reload();
            if (!res.ok) return;
            const next = new DOMParser().parseFromString(await res.text(),'text/html');
            const updated = next.querySelector('#window');
            if (!updated || ['open','serving','done','manual','start','end'].some(k=>updated.dataset[k]!==current.dataset[k]))
                return location.reload();
            if (!staff) return;
            if (current.dataset.code!==updated.dataset.code && !document.querySelector('#issue button:disabled'))
                return location.reload();
            document.querySelector('#recent').replaceWith(next.querySelector('#recent'));
            const manual = document.querySelector('#manual');
            const fresh = next.querySelector('#manual');
            if (manual && !fresh) {
                manual.remove();
                document.querySelector('.manualLink')?.remove();
            } else if (manual && !manual.contains(document.activeElement)) {
                const student = manual.elements.student.value;
                manual.elements.student.replaceChildren(...fresh.elements.student.children);
                manual.elements.student.value = student;
            }
        } catch { /* Retry on the next refresh. */ }
    }
    setInterval(sync,15000);
    const issue = document.querySelector('#issue');
    if (!issue) return;
    const image = document.querySelector('#qr');
    const timer = document.querySelector('#timer');
    const revoke = document.querySelector('#revoke');
    const validity = timer.textContent;
    function clearCode() {
        if (image.src) URL.revokeObjectURL(image.src);
        image.removeAttribute('src');
        image.hidden = true;
        if (revoke) revoke.hidden = true;
    }
    async function showCode(res) {
        image.src = URL.createObjectURL(await res.blob());
        image.hidden = false;
        timer.textContent = validity;
        if (revoke) {
            current.dataset.code = revoke.elements.code.value = res.headers.get('X-Code-Id');
            revoke.hidden = false;
        }
    }
    if (revoke && current.dataset.code) {
        const id = current.dataset.code;
        fetch(`/staff/collection/display?session=${session}`,{cache:'no-store'}).then(res=>{
            if (id!==current.dataset.code || issue.querySelector('button').disabled) return;
            if (res.status===200 && res.headers.get('Content-Type')==='image/png') return showCode(res);
            timer.textContent = 'A counter code is active on another device.';
        }).catch(()=>{ timer.textContent = 'Refresh to restore the displayed code.'; });
    }
    issue.addEventListener('submit',async event => {
        event.preventDefault();
        issue.querySelector('button').disabled = true;
        clearCode();
        timer.textContent = 'Creating code…';
        try {
            const res = await fetch(issue.action,{method:'POST',body:new FormData(issue)});
            if (res.redirected) return location.reload();
            if (!res.ok || res.headers.get('Content-Type')!=='image/png') {
                timer.textContent = res.status===400 ? await res.text() : 'Refresh the page and try again.';
                return;
            }
            await showCode(res);
        } catch {
            timer.textContent = 'Cannot reach the server. Try again.';
        } finally {
            issue.querySelector('button').disabled = false;
        }
    });

    const video = document.querySelector('video');
    const button = document.querySelector('#camera');
    const message = document.querySelector('#cameraMessage');
    const scan = document.querySelector('#scan');
    const confirmScan = document.querySelector('#confirmScan');
    document.querySelector('#cancelScan')?.addEventListener('click',()=>{
        confirmScan.hidden = true;
        scan.elements.token.value = '';
        button.hidden = false;
        message.textContent = 'Cancelled. No collection recorded.';
    });
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d',{willReadFrequently:true});
    let frame;
    function stop() {
        clearTimeout(frame);
        video.srcObject?.getTracks().forEach(track => track.stop());
        video.srcObject = null;
        video.hidden = true;
        button.textContent = 'Start camera';
        message.textContent = 'Camera off.';
    }
    function read() {
        if (!video.srcObject) return;
        if (video.readyState>=2 && video.videoWidth) {
            const scale = Math.min(1,720/Math.max(video.videoWidth,video.videoHeight));
            canvas.width = video.videoWidth*scale;
            canvas.height = video.videoHeight*scale;
            ctx.drawImage(video,0,0,canvas.width,canvas.height);
            const pixels = ctx.getImageData(0,0,canvas.width,canvas.height);
            const code = jsQR(pixels.data,canvas.width,canvas.height,{inversionAttempts:'dontInvert'});
            if (code && /^HB-[PC]-[A-Za-z0-9_-]{43}$/.test(code.data)) {
                stop();
                if (!staff && !code.data.startsWith('HB-C-')) {
                    message.textContent = 'Scan the staff counter code or ask for manual verification.';
                    return;
                }
                scan.elements.token.value = code.data;
                if (staff) {
                    button.disabled = true;
                    message.textContent = 'Verifying…';
                    scan.requestSubmit();
                } else {
                    button.hidden = true;
                    message.textContent = 'Code scanned. Collection has not been recorded yet.';
                    confirmScan.hidden = false;
                    confirmScan.querySelector('button').focus();
                }
                return;
            }
            if (code) message.textContent = 'Use a HostelBite QR code.';
        }
        frame = setTimeout(read,160);
    }
    button.addEventListener('click',async () => {
        if (video.srcObject) return stop();
        button.disabled = true;
        try {
            video.srcObject = await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'}},audio:false});
            if (document.hidden) return stop();
            video.hidden = false;
            await video.play();
            button.textContent = 'Stop camera';
            message.textContent = 'Hold the QR code inside the frame.';
            read();
        } catch {
            stop();
            message.textContent = 'Camera unavailable. Allow camera access on HTTPS or localhost, or use manual verification.';
        } finally {
            button.disabled = false;
        }
    });
    document.addEventListener('visibilitychange',() => { if (document.hidden) stop(); });
    window.addEventListener('pagehide',() => { stop(); clearCode(); });
})();
