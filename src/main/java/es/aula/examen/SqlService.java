package es.aula.examen;
import java.sql.*;import java.util.*;
/** Resultados y metadatos acotados, compartidos por el ejecutor SQL privado. */
public final class SqlService {
 public record Result(List<String> columns,List<List<String>> rows,boolean truncated,long elapsedMs){}
 static List<String> tables(Connection connection)throws SQLException{List<String> tables=new ArrayList<>();try(var s=connection.createStatement()){s.setQueryTimeout(5);s.setMaxRows(132);try(var r=s.executeQuery("SHOW FULL TABLES")){while(r.next()){if("VIEW".equals(r.getString(2)))continue;if(!"BASE TABLE".equals(r.getString(2)))throw new SQLException("Solo se admiten tablas del ejercicio.");tables.add(SqlPolicy.table(r.getString(1)));if(tables.size()>100)throw new SQLException("Demasiadas tablas.");}}}return List.copyOf(tables);}
 static Result collect(ResultSet rs,long elapsed)throws SQLException{var metadata=rs.getMetaData();int columns=metadata.getColumnCount();if(columns>64)throw new IllegalArgumentException("Máximo 64 columnas por resultado.");List<String> headings=new ArrayList<>();for(int i=1;i<=columns;i++){String label=metadata.getColumnLabel(i);headings.add(label.substring(0,Math.min(200,label.length())));}List<List<String>> rows=new ArrayList<>();int length=0;boolean truncated=false;
  while(rs.next()){if(rows.size()==500){truncated=true;break;}List<String> row=new ArrayList<>();for(int i=1;i<=columns;i++){String value=rs.getString(i);if(value!=null){if(value.length()>4096){value=value.substring(0,4096)+"…";truncated=true;}length+=value.length();}row.add(value);}if(length>128*1024){truncated=true;break;}rows.add(Collections.unmodifiableList(row));}return new Result(List.copyOf(headings),List.copyOf(rows),truncated,elapsed);
 }
}
