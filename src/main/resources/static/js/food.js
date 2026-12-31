document.querySelectorAll('.foodEntry').forEach(form=>{
    const {prepared,distributed}=form.elements;
    function update() {
        const ready=prepared.value!=='' && distributed.value!=='';
        const total=Math.round(prepared.valueAsNumber*1000);
        const left=total-Math.round(distributed.valueAsNumber*1000);
        distributed.setCustomValidity(ready && left<0?'Distributed food cannot exceed prepared food.':'');
        form.querySelector('output').value=ready && prepared.validity.valid && distributed.validity.valid
            ? (left/1000).toFixed(3)+' kg'+(total?' · '+(100*left/total).toFixed(1)+'%':'') : '—';
    }
    form.addEventListener('input',update);
    update();
});

if (document.getElementById('attendancePlot')) {
    const days=new Map();
    for (const {dataset:d} of document.querySelectorAll('.mealReport')) {
        const day=days.get(d.date) || {selected:0,collected:0,served:null,left:null};
        day.selected+=Number(d.selected);
        day.collected+=Number(d.collected);
        if (d.served!==undefined) {
            day.served=Number((day.served+Number(d.served)).toFixed(3));
            day.left=Number((day.left+Number(d.left)).toFixed(3));
        }
        days.set(d.date,day);
    }
    const series=(label,key,backgroundColor)=>({label,backgroundColor,borderRadius:4,
        data:Array.from(days.values(),day=>day[key])});
    function plot(id,datasets,stacked) {
        const canvas=document.getElementById(id);
        if (!canvas) return;
        new Chart(canvas,{type:'bar',data:{labels:Array.from(days.keys(),d=>d.slice(5)),datasets},
            options:{maintainAspectRatio:false,animation:false,plugins:{legend:{position:'bottom'}},
                scales:{x:{stacked,grid:{display:false}},y:{stacked,beginAtZero:true,ticks:stacked?{}:{precision:0}}}}});
    }
    plot('attendancePlot',[series('Selected','selected','#92c5ad'),series('Collected','collected','#08765a')],false);
    plot('weightPlot',[series('Distributed (kg)','served','#08765a'),series('Left over (kg)','left','#ef9637')],true);
}
