package com.siyeh.igtest.bugs.mismatched_collection_query_update;

import java.util.*;
import java.io.FileInputStream;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.LinkedBlockingDeque;

public class MismatchedCollectionQueryUpdate {
    private Set foo = new HashSet();
    private Set foo2 = new HashSet();
    private Set bar ;
    private Set bar2 = new HashSet(foo2);
    private Set bal ;

    public void bar()
    {
        foo.add(new Integer(bar.size()));
        boolean found = foo.add(new Integer(bar2.size()));
    }

    public void bar2()
    {
        List barzoom = new ArrayList(3);
        barzoom.add(new Integer(3));
    }

    public List bar4()
    {
        List barzoom = new ArrayList(3);
        barzoom.add(new Integer(3));
        return true?null:barzoom;
    }

    public List bar3()
    {
        List barzoom = new ArrayList(3);
        barzoom.add(new Integer(3));
        return barzoom;
    }

    class Node{
        private SortedSet mChildren;

        public synchronized SortedSet getChildren(){
            if(mChildren == null){
                mChildren = queryChildren();
            }
            return mChildren;
        }

        private SortedSet queryChildren(){
            return null;
        }
    }
    static class SNMP {
        public static final int AGENT_PORT;
        public static final int MANAGER_PORT;

        static {
            int agentPort;
            int mgrPort;
            try {
                Properties p = new Properties();
                p.loadFromXML(new FileInputStream("config/comms.xml"));
                agentPort = Integer.parseInt(p.getProperty("snmp.agent.port"));
                mgrPort = Integer.parseInt(p.getProperty("snmp.manager.port"));
            } catch (Exception e) {
                agentPort = 161;
                mgrPort = 162;

            }
            AGENT_PORT = agentPort;
            MANAGER_PORT = mgrPort;
        }
    }

    class A {
        private final List<String> list = new ArrayList();

        void foo(String s) {
            list.add(s);
        }

        boolean bar(String s, boolean b, Set<String> set2) {
            return (b ? list : set2).contains(s);
        }
    }

    class B {
        private final List<String> list = new ArrayList();

        boolean foo(String s) {
            return list.contains(s);
        }

        void bar(String s, boolean b, Set<String> set2) {
            (b ? list : set2).add(s);
        }
    }

    class C {
        private final BlockingDeque deque =
        new LinkedBlockingDeque();

        {
            try {
                Object o = deque.takeFirst();
                deque.putLast(o);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }

        }
    }

    class Test {
        public String add( String value) {
            List<String> list = getList();
            list.add(value);
            return value;
        }

        private List<String> getList() {
            return null;
        }
    }

  private static String foos() {
    List bar = new ArrayList();
    bar.add("okay");
    return "not " + bar + "";
  }



  public void foo()
  {
    Set localFoo = foo;
  }

  public void foofoo()
  {
    Map<String, String> anotherMap = new HashMap<String, String>();
    SortedMap<String, String> map = new TreeMap<String, String>(anotherMap);
    Iterator<String> it = map.keySet().iterator();
    while(it.hasNext()){
      Object o = it.next();

    }
  }

  class MyClass {
    private  List<String> ourValues = new ArrayList<String>() {{
      Collections.addAll((this), "A", "B", "C");
    }};

    public void foo() {
      for ( String value : ourValues) {}
    }
  }

  class MyClass2 {
    private  List<String> ourValues = new ArrayList<String>() {{
      (this).add("");
    }};

    public void foo() {
      for ( String value : ourValues) {}
    }
  }

  private void updateAttachmentWarning( String message) {
    List<String> includedAttachments;
    if (message instanceof Object &&
        !(includedAttachments = boo()).isEmpty()) {
      if (includedAttachments.size() == 1) {
      }
    }
  }

  List<String> boo() {return null;}
}

class MethReference<E> {
    private String foo(){
        List<E> list = new ArrayList<>();
        forEach(list::add);
        return list.toString();
    }

    private void forEach(I<E> ei) {}
    interface I<E> {
        boolean _(E e);
    }
}
