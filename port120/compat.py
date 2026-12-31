from pathlib import Path
import re
def adapt(folder):
    for p in folder.rglob('*.java'):
        s=p.read_text('utf8')
        s=s.replace('ItemUseAnimation','UseAnim')
        s=s.replace('Math.clamp(','Compat17.clamp(').replace('Thread.ofPlatform()','new Compat17()').replace('Thread.ofVirtual()','new Compat17()').replace('Thread.startVirtualThread(', 'Compat17.spawn(')
        s=s.replace('usage.getFirst()', 'usage.peekFirst()').replace('cells.getFirst()','cells.peekFirst()').replace('.getFirst()', '.get(0)')
        s=s.replace('recent.putFirst(','Compat17.push(recent,').replace('recent.pollLastEntry()','Compat17.pop(recent)')
        s=s.replace('hidden.removeFirst()', 'hidden.remove(hidden.iterator().next())')
        s=s.replace('turns.addFirst(', 'turns.add(0,').replace('a.addFirst("Folder")','a.add(0,"Folder")').replace('entries.addFirst(row)','entries.add(0,row)')
        s=s.replace('recent.addFirst(', 'recent.add(0,').replace('copy.removeFirst()', 'copy.remove(0)')
        if p.name=='PocketActions.java':
            s=s.replace("for(var m:n.messages(who).reversed()){","var history=n.messages(who);for(int mi=history.size()-1;mi>=0;mi--){ var m=history.get(mi);")
        if p.name=='AssistantUI.java':s=s.replace('history.removeFirst()', 'history.remove(0)')
        for n in ['pics','posts','recent']:
            s=s.replace(n+'.removeLast()',n+'.remove('+n+'.size()-1)')
        for n in ['entries','lines','m','ms','result','retries']:
            s=re.sub(r'\b'+n+r'\.getLast\(\)', 'Compat17.last('+n+')',s)
        if p.name=='CommunityApps.java':
            s=s.replace('App a=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),App.class);','''App a;
        try(var reader=new com.google.gson.stream.JsonReader(new StringReader(new String(bytes,StandardCharsets.UTF_8)))){
            reader.setLenient(false);
            a=JSON.getAdapter(App.class).read(reader);
            require(reader.peek()==com.google.gson.stream.JsonToken.END_DOCUMENT);
        }catch(IOException ex){throw new IllegalArgumentException("Invalid app JSON",ex);}''')
        if folder.name=='testsrc':
            s=re.sub(r'((?:\w+\.)+messages\([^)]+\)|list|bundled|fake.transcript|AssistantUI.messages\(List.of.+?"Fast"\))\.getLast\(\)',r'Compat17.last(\1)',s)
            s=s.replace('for(var h:p.hits.reversed())if(h.box().contains(x,y)){h.action().run();return;}', 'for(int i=p.hits.size()-1;i>=0;i--){var h=p.hits.get(i);if(h.box().contains(x,y)){h.action().run();return;}}')
            s=s.replace('try(var workers=Executors.newVirtualThreadPerTaskExecutor()){', 'var workers=Executors.newCachedThreadPool(new Compat17().factory());try(AutoCloseable release=workers::shutdownNow){')
        if p.name=='ArcadeHubTest.java':
            s=s.replace('switch(game){','{').replace('case PinLane pin->','if(game instanceof PinLane pin)')
            s=re.sub(r'case ([A-Z]\w+ \w+)->',r'else if(game instanceof \1)',s).replace("default -> throw","else throw")
        if p.name=='AssistantOfflineTest.java':
            s=s.replace('vanilla-recipes-1.21.11.tsv','vanilla-recipes-1.20.1.tsv').replace('legacy?945:1072','legacy?784:1072')
            s=s.replace('"copper:3 copper ingots",','')
            s=s.replace('has(AssistantOffline.exactVanillaFact("how do i make a copper pickaxe on this server"),"3 copper ingots");','check(AssistantOffline.exactVanillaFact("how do i make a copper pickaxe on this server").isEmpty(),"No copper pickaxe in 1.20.1");')
            s=s.replace('has(AssistantOffline.exactVanillaFact("what is the recipe for a copper shovel"),"1 copper ingot");','check(AssistantOffline.exactVanillaFact("what is the recipe for a copper shovel").isEmpty(),"No copper shovel in 1.20.1");')
        s=s.replace('import static java.lang.Math.*;', 'import static java.lang.Math.*;\nimport static dev.pocket.Compat17.clamp;')
        if p.name=='Wire.java':s=s.replace('queue.get(0)','queue.peekFirst()')
        s=s.replace('pictures.firstEntry().getValue()', 'pictures.values().iterator().next()').replace('pictures.pollFirstEntry().getValue()', 'pictures.remove(pictures.keySet().iterator().next())')
        s=s.replace('savedCheck.resultNow();}catch(IllegalStateException failure)', 'savedCheck.get();}catch(Exception failure)')
        for n in ['texts','heads','legacyDrafts']:
            s=s.replace(n+'.pollFirstEntry()', n+'.remove('+n+'.keySet().iterator().next())')
        p.write_text(s,'utf8')
