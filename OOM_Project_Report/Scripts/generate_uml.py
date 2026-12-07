from pathlib import Path
import base64
import json
import uuid

BASE = Path(__file__).resolve().parents[1]
OUT = BASE / "StarUML"
OUT.mkdir(exist_ok=True)

def ref(item):
    return {"$ref": item["_id"]}

def element(element_type, name=None, owner=None, field="ownedElements", **properties):
    item = {"_type": element_type, "_id": base64.b64encode(uuid.uuid4().bytes).decode(), **properties}
    if name is not None:
        item["name"] = name
    if owner is not None:
        item["_parent"] = ref(owner)
        owner.setdefault(field, []).append(item)
    return item

def diagram(owner, kind, name):
    return element("UML" + kind + "Diagram", name, owner, ownedViews=[])

def node(d, m, x, y, w, h, kind=None, **props):
    return element(kind or m["_type"] + "View", None, d, "ownedViews", model=ref(m),
                   left=x, top=y, width=w, height=h, fillColor="#ffffff", font="Arial;14;0", **props)

def middle(v):
    return (v["left"] + v["width"]//2, v["top"] + v["height"]//2)

def edge(d, m, tail, head, route, kind=None, **props):
    return element(kind or m["_type"]+"View", None, d, "ownedViews", model=ref(m), tail=ref(tail), head=ref(head),
                   points=";".join(f"{x}:{y}" for x,y in route), lineStyle=1, font="Arial;13;0", **props)

def directed(d, owner, typ, a, b, route=None, field="ownedElements", **props):
    m = element("UML"+typ, None, owner, field, source=ref(a[0]), target=ref(b[0]), **props)
    return m, edge(d,m,a[1],b[1],route or [middle(a[1]),middle(b[1])])

def link(d, a, b, labels=("", ""), multiplicity=("", ""), route=None, aggregate=None):
    m = element("UMLAssociation", None, a[0])
    for i, end in enumerate([a,b]):
        # Association ends are owned singular fields in the StarUML metamodel.
        v = element("UMLAssociationEnd", labels[i], reference=ref(end[0]), multiplicity=multiplicity[i])
        v["_parent"] = ref(m)
        if i == 0 and aggregate:
            v["aggregation"] = aggregate
        m[f"end{i+1}"] = v
    return edge(d,m,a[1],b[1],route or [middle(a[1]),middle(b[1])])

def note(d, text, x,y,w,h):
    return element("UMLTextView", None,d,"ownedViews", text=text,left=x,top=y,width=w,height=h,font="Arial;14;0")

def classes(root):
    d=diagram(root,"Class","Class_Diagram")
    def box(name,x,y,w,attrs=(),ops=(),kind="Class",**props):
        m=element("UML"+kind,name,root,**props)
        for n,t,visibility in attrs:
            element("UMLAttribute",n,m,"attributes",type=t,visibility=visibility)
        for n,ret,args in ops:
            op=element("UMLOperation",n,m,"operations",visibility="public",isAbstract=n=="getRecoveryFactor")
            for pn,pt in args:
                element("UMLParameter",pn,op,"parameters",type=pt,direction="in")
            element("UMLParameter","",op,"parameters",type=ret,direction="return")
        v=node(d,m,x,y,w,36+20*(len(attrs)+len(ops)),stereotypeDisplay="label",
               suppressAttributes=not attrs,suppressOperations=not ops)
        return m,v
    def attrs(*pairs): return [(x,y,"private") for x,y in pairs]
    def op(name,ret,*args): return name,ret,args
    def ar(a,b,typ="Dependency",route=None): return directed(d,a[0],typ,a,b,route)
    ui=box("DashboardUIController",24,33,218,attrs(("displayedTrain","String")),[op("show","void")])
    eng=box("ForecastEngine",332,33,373,attrs(("liveStrategy","ETAStrategy"),("fallbackStrategy","ETAStrategy")),
            [op("acceptTelemetry","ForecastUpdate",("packet","TelemetryPacket")),op("view","Optional<TrainView>",("trainNumber","String")),
             op("checkTelemetryTimeouts","void",("time","LocalDateTime"))])
    repo=box("ForecastRepository",794,33,250,attrs(("matchedPredictions","long")),[op("accuracy","Accuracy"),op("latest","Optional<ForecastUpdate>")])
    sim=box("TelemetrySimulator",24,211,218,attrs(("now","LocalDateTime")),[op("advance","void",("minutes","int"))])
    obs=box("DelayObserver",24,380,325,(),[op("onForecastUpdated","void",("update","ForecastUpdate"))],kind="Interface")
    strat=box("ETAStrategy",385,282,330,(),[op("calculateETA","List<ETAForecast>",("train","Train"),("time","LocalDateTime"))],kind="Interface")
    live=box("PriorityRecoveryStrategy",365,414,205)
    dead=box("DeadReckoningStrategy",585,434,205)
    train=box("Train",878,274,251,attrs(("trainNumber","String"),("currentStatus","TrainState"),("sectionProgress","double")),
              [op("getRecoveryFactor","double"),op("position","Position")],isAbstract=True)
    superfast=box("SuperfastTrain",786,530,141)
    express=box("ExpressTrain",944,530,125)
    local=box("PassengerTrain",1084,530,143)
    stop=box("ScheduleEntry",804,665,222,attrs(("sta","LocalDateTime"),("std","LocalDateTime"),("actualArrival","LocalDateTime"),("minHaltMinutes","int")),
             [op("recordArrival","void",("arrival","LocalDateTime"))])
    section=box("TrackSection",456,665,255,attrs(("distanceKm","double"),("historicalAverageSpeed","double"),("conditions","Conditions")),
                [op("speedLimit","double",("snapshot","Conditions"))])
    station=box("Station",721,904,230,attrs(("stationCode","String"),("latitude","double"),("longitude","double")))
    update=box("ForecastUpdate",24,665,235,attrs(("trainNumber","String"),("state","TrainState"),("generatedAt","LocalDateTime")))
    eta=box("ETAForecast",24,904,235,attrs(("stationCode","String"),("sta","LocalDateTime"),("predictedEta","LocalDateTime"),("delayMinutes","double")))
    alert=box("AlertNotificationManager",24,526,237,attrs(("thresholdMinutes","double")))
    ar(ui,eng)
    ar(sim,eng,route=[middle(sim[1]),(302,258),(302,110),middle(eng[1])])
    ar(eng,repo)
    ar(eng,strat)
    ar(live,strat,"InterfaceRealization")
    ar(dead,strat,"InterfaceRealization")
    ar(alert,obs,"InterfaceRealization")
    ar(ui,obs,"InterfaceRealization",[(24,75),(9,75),(9,434),middle(obs[1])])
    ar(eng,train,route=[(701,150),(747,150),(747,307),middle(train[1])])
    for child in [superfast,express,local]: ar(child,train,"Generalization")
    link(d,train,stop,("","schedule"),("1","2..*"),[middle(train[1]),(1001,477),(764,477),(764,698),middle(stop[1])])
    link(d,train,section,("","sections"),("0..*","1..*"),[middle(train[1]),(975,470),(568,470),(568,615),middle(section[1])])
    link(d,section,station,("","destination"),("0..*","1"),[(600,742),(600,946),middle(station[1])])
    link(d,section,station,("","source"),("0..*","1"),[middle(section[1]),(680,895),middle(station[1])])
    link(d,stop,station,("","station"),("0..*","1"))
    link(d,update,eta,("","forecasts"),("1","0..*"),aggregate="composite")
    note(d,"ForecastUpdate owns its forecast snapshot. Train routes share TrackSection instances.",24,1090,1100,22)

def states(root):
    machine=element("UMLStateMachine","Train status lifecycle",root)
    region=element("UMLRegion",None,machine,"regions")
    d=diagram(machine,"Statechart","State_Diagram")
    def v(name,x,y,w,h,typ="State",**props):
        m=element("UML"+typ,name,region,"vertices",**props)
        return m,node(d,m,x,y,w,h)
    initial=v("",40,61,22,22,"Pseudostate",kind="initial")
    scheduled=v("SCHEDULED",120,45,163,50)
    choice=v("",404,303,25,25,"Pseudostate",kind="choice")
    on=v("ON_TIME",670,45,150,52)
    late=v("DELAYED",670,174,150,52)
    halt=v("HALTED",670,310,150,52)
    dead=v("DEAD_RECKONING",93,536,201,58)
    done=v("COMPLETED",670,482,150,55)
    final=v("",895,497,24,24,"FinalState")
    def t(a,b,trigger="",guard="",route=None):
        m,e=directed(d,region,"Transition",a,b,route,"transitions",guard=guard)
        if trigger:
            element("UMLEvent",trigger,m,"triggers")
        return e
    t(initial,scheduled)
    t(scheduled,choice,"accepted fix")
    t(choice,on,guard="otherwise, delay ≤ 5 min",route=[middle(choice[1]),(550,71),middle(on[1])])
    t(choice,late,guard="otherwise, delay > 5 min",route=[middle(choice[1]),(548,200),middle(late[1])])
    t(choice,halt,guard="nonterminal, between stops, zero speed")
    t(choice,done,guard="final stop fix in geofence",route=[middle(choice[1]),(555,509),middle(done[1])])
    t(done,final)
    t(scheduled,dead,"watchdog","no first fix > 10 min after origin STD",[(201,70),(61,151),(61,563),middle(dead[1])])
    t(dead,choice,"accepted fresh fix")
    note(d,"Each accepted fix in ON_TIME, DELAYED or HALTED also re-evaluates the same choice.",328,608,650,25)
    note(d,"Watchdog: any nonterminal status can enter or refresh DEAD_RECKONING when its fix is stale.",328,645,690,26)
    note(d,"Rejected fixes leave the status and latest snapshot unchanged.",328,682,660,25)

def use_cases(root):
    d=diagram(root,"UseCase","Use_Case_Diagram")
    subject=element("UMLUseCaseSubject","Coaching Train ETA",root)
    boundary=node(d,subject,187,30,730,500)
    def actor(name,x,y):
        m=element("UMLActor",name,root)
        return m,node(d,m,x,y,112,94,stereotypeDisplay="label",suppressAttributes=True,suppressOperations=True)
    passenger=actor("Passenger",26,100)
    admin=actor("Administrator",26,337)
    def uc(name,x,y,w):
        m=element("UMLUseCase",name,subject)
        v=node(d,m,x,y,w,62,containerView=ref(boundary),suppressAttributes=True,suppressOperations=True)
        boundary.setdefault("containedViews",[]).append(ref(v))
        return m,v
    route=uc("Look up train and view route",229,75,248)
    alerts=uc("Read delay alerts",229,167,248)
    sign=uc("Sign in to admin console",239,277,238)
    change=uc("Apply or clear disruption",239,369,238)
    accuracy=uc("View prediction MAE",239,456,228)
    recalc=uc("Recalculate affected ETAs",615,369,255)
    out=uc("Sign out",620,268,220)
    for x,y in [(passenger,route),(passenger,alerts),(admin,sign),(admin,change),(admin,accuracy),(admin,out)]:
        way=None
        if y==out: way=[middle(admin[1]),(162,240),(520,240),middle(out[1])]
        link(d,x,y,route=way)
    directed(d,change[0],"Include",change,recalc)
    note(d,"An active admin session is a precondition for disruption updates, accuracy, and sign-out.",228,557,720,37)

def sequence(root):
    coll=element("UMLCollaboration","Passenger forecast collaboration",root)
    inter=element("UMLInteraction","Push forecast and read latest snapshot",coll)
    d=diagram(inter,"Sequence","Sequence_Diagram")
    node(d,d,20,23,1110,628,"UMLFrameView")
    lines=[]
    for n,x,w in [("Passenger",48,132),("Dashboard",247,143),("ForecastEngine",457,149),("Repository",699,143),("Simulator",933,144)]:
        role=element("UMLAttribute",n,coll,"attributes")
        life=element("UMLLifeline",n,inter,"participants",represent=ref(role))
        v=node(d,life,x,62,w,559,"UMLSeqLifelineView")
        lv=element("UMLLinePartView",None,v,"subViews",model=ref(life))
        v["linePart"]=ref(lv)
        lines.append((life,v,lv))
    frag=element("UMLCombinedFragment",None,inter,"fragments",interactionOperator="alt")
    valid=element("UMLInteractionOperand",None,frag,"operands",guard="valid packet")
    rejected=element("UMLInteractionOperand",None,frag,"operands",guard="rejected packet")
    frame=node(d,frag,222,150,890,284,"UMLCombinedFragmentView")
    compartment=element("UMLInteractionOperandCompartmentView",None,frame,"subViews",model=ref(frag))
    frame["operandCompartment"]=ref(compartment)
    for operand, y, height in [(valid,176,190),(rejected,366,65)]:
        element("UMLInteractionOperandView",None,compartment,"subViews",model=ref(operand),
                left=222,top=y,width=890,height=height)
    def msg(i,j,n,y,kind="synchCall"):
        a,va,la=lines[i]; b,vb,lb=lines[j]
        m=element("UMLMessage",n,inter,"messages",source=ref(a),target=ref(b),messageSort=kind)
        x1,x2=middle(va)[0],middle(vb)[0]
        route=[(x1,y),(x2,y)] if i!=j else [(x1,y),(x1+30,y),(x1+30,y+17),(x1,y+17)]
        edge(d,m,la,lb,route,"UMLSeqMessageView")
    msg(4,2,"acceptTelemetry(packet)",132)
    msg(2,2,"calculateAndSave (strategy selected)",205)
    msg(2,3,"save(update, schedule)",246)
    msg(3,2,"commit completed",278,"reply")
    msg(2,1,"onForecastUpdated(update)",315)
    msg(2,4,"ForecastUpdate",349,"reply")
    msg(2,4,"IllegalArgumentException",416,"reply")
    msg(0,1,"Search(train number)",477)
    msg(1,2,"view(trainNumber)",516)
    msg(2,3,"latest(trainNumber) [registered train]",551)
    msg(2,1,"TrainView or empty",589,"reply")
    msg(1,0,"route rows or Train not found",615,"reply")

def activity(root):
    act=element("UMLActivity","One forecast update attempt",root)
    d=diagram(act,"Activity","Activity_Diagram")
    lanes=[]
    for n,x,w in [("Trigger",28,217),("ForecastEngine",245,510),("Audit and observers",755,270)]:
        m=element("UMLActivityPartition",n,act,"groups")
        lanes.append((m,node(d,m,x,34,w,850,"UMLSwimlaneView")))
    def a(n,x,y,w,h,kind="Action",lane=1):
        group,view=lanes[lane]
        m=element("UML"+kind,n,group,"nodes")
        view_type = "UMLActionView" if kind == "Action" else "UMLControlNodeView"
        v=node(d,m,x,y,w,h,view_type,containerView=ref(view))
        view.setdefault("containedViews",[]).append(ref(v))
        return m,v
    start=a("",124,82,23,23,"InitialNode",0)
    request=a("Telemetry or recalculation",47,134,178,50,lane=0)
    type_=a("",313,146,25,25,"DecisionNode")
    validation=a("Validate incoming packet",344,210,193,46)
    valid=a("",429,280,25,25,"DecisionNode")
    rejected=a("Reject without saving",535,270,184,45)
    err=a("",619,339,23,23,"ActivityFinalNode")
    apply=a("Apply telemetry and status",351,342,183,46)
    merge=a("",429,428,25,25,"MergeNode")
    stale=a("",429,480,25,25,"DecisionNode")
    live=a("Calculate with priority strategy",276,555,201,47)
    dr=a("Calculate with dead reckoning",520,555,208,47)
    join=a("",493,645,25,25,"MergeNode")
    save=a("Commit forecast and observations",775,630,230,54,lane=2)
    publish=a("Publish committed update",775,726,230,48,lane=2)
    end=a("",880,821,25,25,"ActivityFinalNode",2)
    def f(x,y,g="",route=None):
        directed(d,act,"ControlFlow",x,y,route,"edges",guard=g)
    f(start,request)
    f(request,type_)
    f(type_,validation,"packet")
    f(type_,merge,"recalculation",[middle(type_[1]),(278,158),(278,440),middle(merge[1])])
    f(validation,valid)
    f(valid,rejected,"invalid")
    f(rejected,err)
    f(valid,apply,"valid")
    f(apply,merge)
    f(merge,stale)
    f(stale,live,"fresh / completed")
    f(stale,dr,"stale and unfinished")
    f(live,join)
    f(dr,join)
    f(join,save)
    f(save,publish)
    f(publish,end)

def validate(project):
    ids={}
    refs=[]
    def walk(obj, owner=None):
        if isinstance(obj,dict):
            if "$ref" in obj:
                refs.append(obj["$ref"])
                return
            if "_id" in obj:
                assert obj["_id"] not in ids
                ids[obj["_id"]]=obj
                assert obj.get("_parent")==({"$ref":owner} if owner else None),obj
                owner=obj["_id"]
            for value in obj.values(): walk(value,owner)
        elif isinstance(obj,list):
            for child in obj: walk(child,owner)
    walk(project)
    assert set(refs)<=ids.keys(),set(refs)-ids.keys()

def build(generators,name):
    project=element("Project","Coaching Train ETA")
    model=element("UMLModel","Coaching Train ETA system",project)
    for fn in generators: fn(model)
    validate(project)
    (OUT/(name+".mdj")).write_text(json.dumps(project,ensure_ascii=False,indent=2),encoding="utf-8")

generators=[classes,states,use_cases,sequence,activity]
for fn,name in zip(generators,["Class","State","Use_Case","Sequence","Activity"]):
    build([fn],name+"_Diagram")
build(generators,"Train_ETA_System")
