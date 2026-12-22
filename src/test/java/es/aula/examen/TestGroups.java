package es.aula.examen;
import java.util.*;
class TestGroups {
 static Admissions.Config config(int max,boolean open,List<String> names,List<String> prefixes,int timeout){var all=new ArrayList<String>(names);for(String prefix:prefixes){for(int i=0;i<100;i++)all.add(prefix+i);for(String suffix:List.of("a","b","ana"," ANA"))all.add(prefix+suffix);}return new Admissions.Config(max,open,List.of(new Admissions.Group("general","General",all)),timeout);}
}
