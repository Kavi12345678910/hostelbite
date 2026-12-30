(() => {
    const issue = document.querySelector('#issue');
    if (!issue) return;
    const image = document.querySelector('#qr');
    const timer = document.querySelector('#timer');
    const revoke = document.querySelector('#revoke');
    let interval;
    function clearCode() {
        clearInterval(interval);
        if (image.src) URL.revokeObjectURL(image.src);
        image.removeAttribute('src');
        image.hidden = true;
        if (revoke) revoke.hidden = true;
    }
    issue.addEventListener('submit',async event => {
        event.preventDefault();
        issue.querySelector('button').disabled = true;
        clearCode();
        timer.textContent = 'Creating code…';
        const start = performance.now();
        try {
            const res = await fetch(issue.action,{method:'POST',body:new FormData(issue)});
            if (res.redirected) return location.reload();
            if (!res.ok || res.headers.get('Content-Type')!=='image/png') {
                timer.textContent = res.status===400 ? await res.text() : 'Refresh the page and try again.';
                return;
            }
            image.src = URL.createObjectURL(await res.blob());
            image.hidden = false;
            if (revoke) {
                revoke.elements.code.value = res.headers.get('X-Code-Id');
                revoke.hidden = false;
            }
            const end = start + Number(res.headers.get('X-Seconds'))*1000;
            const tick = () => {
                const left = Math.ceil((end-performance.now())/1000);
                timer.textContent = left>0 ? `Expires in ${left}s` : 'Code expired. Generate a new one.';
                if (left<=0) clearCode();
            };
            interval = setInterval(tick,500);
            tick();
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
                button.disabled = true;
                message.textContent = 'Verifying…';
                scan.elements.token.value = code.data;
                scan.requestSubmit();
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
