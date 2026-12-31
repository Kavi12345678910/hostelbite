const mealScores = [...document.querySelectorAll('[data-score]')];
new Chart(document.getElementById('ratings'), {
    type: 'bar',
    data: {
        labels: mealScores.map(item => item.dataset.label),
        datasets: [{data: mealScores.map(item => Number(item.dataset.score)),
            backgroundColor: ['#08795b','#da801b','#7667ac'],borderRadius: 8,maxBarThickness: 46}]
    },
    options: {
        animation: false, maintainAspectRatio: false,
        scales: {y: {min: 0,max: 5,ticks: {stepSize: 1}},x: {grid: {display: false}}},
        plugins: {legend: {display: false}}
    }
});
