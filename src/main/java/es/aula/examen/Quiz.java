package es.aula.examen;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class Quiz {
 private Quiz(){}
 public record Option(String id,String text){}
 public record Question(String id,String text,boolean multiple,List<Option> options,List<String> correct){}
 public record Spec(List<Question> questions,boolean shuffleQuestions,boolean shuffleOptions){public Spec{questions=questions==null?List.of():List.copyOf(questions);}}
 public static Spec empty(){return new Spec(List.of(),false,false);}
 public static void validate(Spec spec){
  if(spec==null||spec.questions().size()>50)throw new IllegalArgumentException("Test: máximo 50 preguntas.");
  Set<String> ids=new HashSet<>();
  for(var q:spec.questions()){
   if(q==null||!validId(q.id())||!ids.add(q.id())||q.text()==null||q.text().isBlank()||q.text().length()>8192||q.options()==null||q.options().size()<2||q.options().size()>6||q.correct()==null)throw new IllegalArgumentException("Pregunta no válida: texto obligatorio, 2–6 opciones e identificador único.");
   Set<String> options=new HashSet<>();for(var o:q.options())if(o==null||!validId(o.id())||!options.add(o.id())||o.text()==null||o.text().isBlank()||o.text().length()>2048)throw new IllegalArgumentException("Opción de test no válida.");
   if(q.correct().isEmpty()||new HashSet<>(q.correct()).size()!=q.correct().size()||!options.containsAll(q.correct())||(!q.multiple()&&q.correct().size()!=1))throw new IllegalArgumentException("Indica la solución: una opción para respuesta única, una o varias para multirrespuesta.");
  }
 }
 private static boolean validId(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,64}");}
 public static Map<String,List<String>> answers(Spec spec,Map<String,List<String>> source){
  if(source==null)return Map.of();if(source.size()>50)throw new IllegalArgumentException("Demasiadas respuestas.");
  var result=new LinkedHashMap<String,List<String>>();
  for(var entry:source.entrySet()){
   var q=spec.questions().stream().filter(x->x.id().equals(entry.getKey())).findFirst().orElseThrow(()->new IllegalArgumentException("Pregunta desconocida."));
   var selected=entry.getValue();if(selected==null||selected.size()>q.options().size()||new HashSet<>(selected).size()!=selected.size()||(!q.multiple()&&selected.size()>1)||!q.options().stream().map(Option::id).toList().containsAll(selected))throw new IllegalArgumentException("Respuesta no válida.");
   if(!selected.isEmpty())result.put(entry.getKey(),List.copyOf(selected));
  }
  return Collections.unmodifiableMap(result);
 }
 private static Random random(String seed){try{byte[] hash=MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));return new Random(java.nio.ByteBuffer.wrap(hash).getLong());}catch(Exception e){throw new IllegalStateException(e);}}
 public static Map<String,Object> student(Spec spec,String seed){
  var questions=new ArrayList<>(spec.questions());if(spec.shuffleQuestions())Collections.shuffle(questions,random(seed+"/questions"));
  var result=new ArrayList<Map<String,Object>>();
  for(var q:questions){var options=new ArrayList<>(q.options());if(spec.shuffleOptions())Collections.shuffle(options,random(seed+"/options/"+q.id()));result.add(Map.of("id",q.id(),"text",q.text(),"multiple",q.multiple(),"options",options));}
  return Map.of("questions",result);
 }
 public static String responses(Spec spec,Map<String,List<String>> selected){
  var out=new StringBuilder();int n=0;for(var q:spec.questions()){
   out.append("\nPregunta ").append(++n).append(": ").append(q.text()).append('\n');var picks=selected.getOrDefault(q.id(),List.of());
   for(int i=0;i<q.options().size();i++){var o=q.options().get(i);out.append(picks.contains(o.id())?"[X] ":"[ ] ").append((char)('A'+i)).append(") ").append(o.text()).append('\n');}
   if(picks.isEmpty())out.append("Sin responder.\n");
  }return out.toString();
 }
 public static String correction(TaskCatalog.Task task,Map<String,List<String>> selected){
  var yes=new ArrayList<Integer>();var no=new ArrayList<Integer>();var blank=new ArrayList<Integer>();int n=0;
  for(var q:task.quiz().questions()){n++;var picks=selected.getOrDefault(q.id(),List.of());if(picks.isEmpty())blank.add(n);else if(new HashSet<>(picks).equals(new HashSet<>(q.correct())))yes.add(n);else no.add(n);}
  double grade=n==0?0:10.0*yes.size()/n;
  return "\nCORRECCIÓN DEL TEST: "+task.name()+"\nAcertadas: "+numbers(yes)+"\nFalladas: "+numbers(no)+"\nSin responder: "+numbers(blank)+"\nAciertos: "+yes.size()+"\nFallos: "+no.size()+"\nSin responder: "+blank.size()+"\nNota: "+String.format(Locale.forLanguageTag("es"),"%.2f",grade)+" / 10\n";
 }
 private static String numbers(List<Integer> values){return values.isEmpty()?"ninguna":String.join(", ",values.stream().map(String::valueOf).toList());}
}
