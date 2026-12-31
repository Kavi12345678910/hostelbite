// Keep private text and account details off the lock screen, including on shared devices.
self.addEventListener('push', event => {
    event.waitUntil(self.registration.showNotification('HostelBite', {
        body:'There is a new update in your inbox.', icon:'/images/mark.svg', tag:'hostelbite-inbox'
    }));
});
self.addEventListener('notificationclick',event=>{
    event.notification.close();
    event.waitUntil(clients.openWindow('/notifications'));
});
