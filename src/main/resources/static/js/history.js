const historyData = document.querySelector('.historyChart').dataset;
const results = [Number(historyData.collected),Number(historyData.missed)];
const noResults = results.every(n => n===0);
new Chart(document.getElementById('attendanceChart'), {
    type:'doughnut',
    data: {
        labels:noResults ? ['No completed meals'] : ['Collected','Missed'],
        datasets:[{data:noResults ? [1] : results, backgroundColor:noResults ? ['#b8dbce'] : ['#047857','#dc2626'],borderWidth:0}]
    },
    options:{maintainAspectRatio:false,cutout:'75%',animation:false,
        plugins:{legend:{display:false},tooltip:{enabled:!noResults}}}
});
