package es.aula.examen;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.core.StreamReadConstraints;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Validated portable simulator documents, never executed on the server. */
final class NetworkLab {
 static final int MAX_CHARS=512*1024, MAX_DEVICES=100, MAX_LINKS=300;
 private static final ObjectMapper JSON=new ObjectMapper(com.fasterxml.jackson.core.JsonFactory.builder().streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(40).maxStringLength(MAX_CHARS).build()).build());
 static String empty(String name){var lab=new LinkedHashMap<String,Object>();lab.put("id","lab-aula");lab.put("name",name);lab.put("devices",List.of());lab.put("links",List.of());lab.put("notes",List.of());try{return JSON.writeValueAsString(Map.of("format","netsim-lab","version",1,"seed",1,"lab",lab));}catch(IOException e){throw new IllegalStateException(e);}}
 static String parse(String text){
  if(text==null||text.isBlank()||text.length()>MAX_CHARS)throw new IllegalArgumentException("Topología: máximo 512 Ki caracteres.");
  try{
   JsonNode doc;
   if(text.stripLeading().startsWith("{"))doc=JSON.readTree(text);
   else{var options=new LoaderOptions();options.setMaxAliasesForCollections(0);options.setAllowDuplicateKeys(false);options.setNestingDepthLimit(32);options.setCodePointLimit(MAX_CHARS);Object loaded=new Yaml(new SafeConstructor(options)).load(text);doc=JSON.valueToTree(loaded);}
   if(doc!=null&&doc.path("lab").isObject())((com.fasterxml.jackson.databind.node.ObjectNode)doc.path("lab")).remove("lesson");
   validateNode(doc);
   String result=JSON.writeValueAsString(doc);if(result.length()>MAX_CHARS)throw new IllegalArgumentException("Topología demasiado grande.");return result;
  }catch(IllegalArgumentException e){throw e;}catch(Exception e){throw new IllegalArgumentException("Archivo de redes no válido: utiliza una exportación .netsim.yaml o .netsim.json.");}
 }
 static void validate(String json){if(json==null||json.length()>MAX_CHARS)throw new IllegalArgumentException("Topología demasiado grande.");try{validateNode(JSON.readTree(json));}catch(IllegalArgumentException e){throw e;}catch(IOException e){throw new IllegalArgumentException("Topología JSON no válida.");}}
 private static void validateNode(JsonNode doc){
  if(doc==null||!doc.isObject()||!doc.path("format").asText().equals("netsim-lab")||doc.path("version").asInt()!=1||!doc.path("lab").isObject())throw new IllegalArgumentException("Formato de topología no compatible.");
  var lab=doc.path("lab");if(!lab.path("id").isTextual()||lab.path("id").asText().isBlank()||lab.path("id").asText().length()>128||lab.has("lesson")||!lab.path("name").isTextual()||lab.path("name").asText().length()>200||!lab.path("devices").isArray()||!lab.path("links").isArray()||!lab.path("notes").isArray()||lab.path("devices").size()>MAX_DEVICES||lab.path("links").size()>MAX_LINKS||lab.path("notes").size()>100)throw new IllegalArgumentException("Máximo 100 equipos, 300 enlaces y 100 notas por laboratorio.");
  var ids=new HashSet<String>();
  for(var device:lab.path("devices")){
   String id=device.path("id").asText();if(id.isBlank()||id.length()>100||!ids.add(id)||!device.path("config").isObject()||!Set.of("router","switch","poeswitch","l3switch","datacenter","pc","server","wlc","ap","laptop","phone").contains(device.path("kind").asText()))throw new IllegalArgumentException("Equipo no válido o repetido.");
  }
  int[] budget={0};walk(doc,0,budget);
 }
 private static void walk(JsonNode node,int depth,int[] budget){
  if(depth>32||++budget[0]>60000)throw new IllegalArgumentException("La topología es demasiado compleja.");
  if(node.isTextual()&&node.textValue().length()>65536)throw new IllegalArgumentException("Texto de topología demasiado largo.");
  if(node.isObject()){var fields=node.fields();while(fields.hasNext()){var f=fields.next();if(Set.of("__proto__","prototype","constructor").contains(f.getKey()))throw new IllegalArgumentException("Propiedad de topología no permitida.");walk(f.getValue(),depth+1,budget);}}else if(node.isArray())for(var child:node)walk(child,depth+1,budget);
 }
 static boolean has(TaskDrafts.Draft draft){return draft!=null&&draft.work().values().stream().anyMatch(w->!w.network().isEmpty());}
 static byte[] zip(TaskDrafts.Draft draft)throws IOException{var bytes=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){for(var entry:draft.work().entrySet()){String document=entry.getValue().network();if(document.isEmpty())continue;if(!entry.getKey().matches("[a-f0-9]{32}"))throw new IOException("Identificador de tarea inválido.");validate(document);ZipEntry item=new ZipEntry(entry.getKey()+".netsim.json");item.setTime(0);zip.putNextEntry(item);zip.write(document.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}}return bytes.toByteArray();}
}
