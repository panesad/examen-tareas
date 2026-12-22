package es.aula.examen;
import java.sql.*;import java.util.*;
/** Metadata only. Never reads student rows or accepts SQL supplied by the client. */
final class SqlDiagram {
 public record Column(String name,String type,boolean nullable,boolean primary,boolean unique,boolean foreign){}
 public record Key(String name,List<String> columns,boolean primary){}
 public record Table(String name,List<Column> columns,List<Key> keys){}
 public record Relation(String name,String from,List<String> columns,String to,List<String> references,String onUpdate,String onDelete){}
 public record Schema(List<Table> tables,List<Relation> relations){}
 private record Field(String name,String type,boolean nullable){}
 private static class Foreign{String name,from,to,update,delete;List<String> columns=new ArrayList<>(),refs=new ArrayList<>();}
 static Schema read(Connection c)throws SQLException{
  var names=SqlService.tables(c);if(names.size()>30)throw new SQLException("Demasiadas tablas.");
  var fields=new LinkedHashMap<String,List<Field>>();var keys=new LinkedHashMap<String,LinkedHashMap<String,List<String>>>();for(String name:names){fields.put(name,new ArrayList<>());keys.put(name,new LinkedHashMap<>());}
  try(var s=c.createStatement()){s.setQueryTimeout(5);s.setMaxRows(2001);try(var r=s.executeQuery("SELECT TABLE_NAME,COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() ORDER BY TABLE_NAME,ORDINAL_POSITION")){int count=0;while(r.next()){if(++count>2000)throw new SQLException("Demasiados campos para el diagrama.");var table=fields.get(r.getString(1));if(table!=null)table.add(new Field(r.getString(2),r.getString(3),"YES".equals(r.getString(4))));}}}
  try(var s=c.createStatement()){s.setQueryTimeout(5);s.setMaxRows(4001);try(var r=s.executeQuery("SELECT TABLE_NAME,INDEX_NAME,COLUMN_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND NON_UNIQUE=0 ORDER BY TABLE_NAME,INDEX_NAME,SEQ_IN_INDEX")){int count=0;while(r.next()){if(++count>4000)throw new SQLException("Demasiados índices.");var table=keys.get(r.getString(1));if(table!=null&&r.getString(3)!=null)table.computeIfAbsent(r.getString(2),k->new ArrayList<>()).add(r.getString(3));}}}
  var foreign=new LinkedHashMap<String,Foreign>();
  try(var s=c.createStatement()){s.setQueryTimeout(5);s.setMaxRows(2001);try(var r=s.executeQuery("SELECT k.TABLE_NAME,k.CONSTRAINT_NAME,k.COLUMN_NAME,k.REFERENCED_TABLE_NAME,k.REFERENCED_COLUMN_NAME,r.UPDATE_RULE,r.DELETE_RULE FROM information_schema.KEY_COLUMN_USAGE k JOIN information_schema.REFERENTIAL_CONSTRAINTS r ON r.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND r.TABLE_NAME=k.TABLE_NAME AND r.CONSTRAINT_NAME=k.CONSTRAINT_NAME WHERE k.TABLE_SCHEMA=DATABASE() AND k.REFERENCED_TABLE_SCHEMA=DATABASE() ORDER BY k.TABLE_NAME,k.CONSTRAINT_NAME,k.ORDINAL_POSITION")){int count=0;while(r.next()){if(++count>2000)throw new SQLException("Demasiadas relaciones.");String from=r.getString(1),name=r.getString(2),to=r.getString(4);if(!fields.containsKey(from)||!fields.containsKey(to))continue;String id=from+"\0"+name;var f=foreign.computeIfAbsent(id,k->new Foreign());f.from=from;f.name=name;f.to=to;f.columns.add(r.getString(3));f.refs.add(r.getString(5));f.update=r.getString(6);f.delete=r.getString(7);}}}
  var tables=new ArrayList<Table>();
  for(String name:names){var index=keys.get(name);var columns=new ArrayList<Column>();for(var f:fields.get(name)){boolean pk=index.getOrDefault("PRIMARY",List.of()).contains(f.name),uq=index.entrySet().stream().anyMatch(e->!e.getKey().equals("PRIMARY")&&e.getValue().contains(f.name)),fk=foreign.values().stream().anyMatch(e->e.from.equals(name)&&e.columns.contains(f.name));columns.add(new Column(f.name,f.type,f.nullable,pk,uq,fk));}tables.add(new Table(name,List.copyOf(columns),index.entrySet().stream().map(e->new Key(e.getKey(),List.copyOf(e.getValue()),e.getKey().equals("PRIMARY"))).toList()));}
  var relations=foreign.values().stream().map(f->new Relation(f.name,f.from,List.copyOf(f.columns),f.to,List.copyOf(f.refs),f.update,f.delete)).toList();return new Schema(List.copyOf(tables),relations);
 }
}
