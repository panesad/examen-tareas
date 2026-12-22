package es.aula.examen;
import org.springframework.stereotype.Service;
import java.util.*;import java.sql.*;import java.io.*;import java.security.SecureRandom;import java.util.concurrent.*;import java.util.concurrent.locks.*;
@Service public class TaskSql {
 public static class Busy extends RuntimeException{}public static class Unavailable extends RuntimeException{public Unavailable(String s){super(s);}}
 public record StatementResult(int number,List<String> columns,List<List<String>> rows,boolean truncated,long affected,String error){}
 public record Status(boolean configured,boolean ready,List<String> tables,String message){}
 public record ScriptResult(List<StatementResult> results,boolean completed){}
 private static class Space{final String db,user,password;final ReentrantLock lock=new ReentrantLock();volatile boolean gone,ready,springActive;boolean views,routines;Space(String db,String password){this.db=db;user=db;this.password=password;}}
 private volatile boolean restarted;private final PrivateSqlSettings settings;private final TaskCatalog tasks;private final Admissions admissions;
 private final ConcurrentMap<String,Space> spaces=new ConcurrentHashMap<>();private final Set<Space> garbage=ConcurrentHashMap.newKeySet();private final Semaphore slots=ClassroomRuntime.enabled?ClassroomRuntime.sqlSlots:new Semaphore(4,true);
 private final ExecutorService cleaner=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"sql-cleaner");t.setDaemon(true);return t;});
 public TaskSql(PrivateSqlSettings s,TaskCatalog t,Admissions a){settings=s;tasks=t;admissions=a;a.onRemoval(this::remove);if(s.configured())cleanupRestart();}
 private static String secret(){byte[] bytes=new byte[24];new SecureRandom().nextBytes(bytes);return HexFormat.of().formatHex(bytes);}
 private void valid(String permit,String task){if(!admissions.isActive(permit))throw new JavaWorkspaces.Gone();tasks.authorized(permit,task);tasks.requireDatabase(task);if(!settings.configured())throw new Unavailable(settings.problem());}
 private Space space(String permit,String task){valid(permit,task);if(!restarted){cleanupRestart();if(!restarted)throw new Unavailable("No se pudo limpiar SQL al iniciar. Revisa MySQL y reintenta.");}String key=permit+":"+task;Space w=spaces.computeIfAbsent(key,k->{
  var taskConfig=tasks.get(task);
  Space next=new Space(settings.prefix+"w"+UUID.randomUUID().toString().replace("-","").substring(0,16),secret());
  next.views=taskConfig.type().equals("sql");
  next.routines=next.views&&Boolean.TRUE.equals(taskConfig.resources().procedures());
  return next;
 });if(!admissions.isActive(permit)){if(spaces.remove(key,w)){w.gone=true;garbage.add(w);cleaner.submit(()->clean(w));}throw new JavaWorkspaces.Gone();}return w;}
 private static String q(String name){if(!name.matches("[a-z0-9]+"))throw new IllegalArgumentException();return "`"+name+"`";}
 private Connection client(Space w)throws SQLException{Connection c=settings.open(w.db,w.user,w.password);try(var s=c.createStatement()){s.execute("SET SESSION sql_mode='STRICT_TRANS_TABLES,NO_ENGINE_SUBSTITUTION'");s.execute("SET SESSION max_execution_time=5000");s.execute("SET SESSION cte_max_recursion_depth=100");s.execute("SET SESSION lock_wait_timeout=5");s.execute("SET SESSION innodb_lock_wait_timeout=5");}catch(SQLException e){c.close();throw e;}return c;}
 private void drop(Space w)throws SQLException{try(var c=settings.admin();var s=c.createStatement()){s.setQueryTimeout(10);s.execute("DROP DATABASE IF EXISTS "+q(w.db));s.execute("DROP USER IF EXISTS '"+w.user+"'@'localhost'");}}
 private void initialize(Space w,String script)throws SQLException{w.ready=false;drop(w);try(var c=settings.admin();var s=c.createStatement()){s.setQueryTimeout(10);s.execute("CREATE DATABASE "+q(w.db)+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");s.execute("CREATE USER '"+w.user+"'@'localhost' IDENTIFIED BY '"+w.password+"' WITH MAX_USER_CONNECTIONS 3");String permissions="SELECT,INSERT,UPDATE,DELETE,CREATE,ALTER,DROP,INDEX,REFERENCES";
 if(w.views)permissions+=",CREATE VIEW,SHOW VIEW";
 if(w.routines)permissions+=",CREATE ROUTINE,ALTER ROUTINE,EXECUTE";
 s.execute("GRANT "+permissions+" ON "+q(w.db)+".* TO '"+w.user+"'@'localhost'");}try(var c=client(w);var s=c.createStatement()){s.setQueryTimeout(10);long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);for(String part:script.isBlank()?List.<String>of():SqlPolicy.script(script).statements()){if(System.nanoTime()>deadline)throw new SQLException("La carga supera 60 segundos.");s.execute(part);}SqlService.tables(c);}w.ready=true;}
 public final class Program implements AutoCloseable {
  private final Space space;private boolean closed;
  private Program(Space space){this.space=space;}
  Map<String,String> environment(){return Map.of("AULA_DB_HOST","127.0.0.1","AULA_DB_PORT","13306","AULA_DB_NAME",space.db,"AULA_DB_USER",space.user,"AULA_DB_PASSWORD",space.password,"AULA_DB_URL","jdbc:mysql://127.0.0.1:13306/"+space.db+"?connectTimeout=3000&socketTimeout=5000&sslMode=DISABLED&allowPublicKeyRetrieval=true&allowLoadLocalInfile=false&characterEncoding=UTF-8");}
  public String warning(){try(var c=client(space)){quota(c);return "";}catch(SQLException e){return "No se pudo verificar la cuota de la base. Si has superado 30 tablas o 16 MiB, restablece la base antes de continuar.";}}
  @Override public String toString(){return "Program[credenciales privadas]";}
  @Override public void close(){if(closed)return;closed=true;try{killOwnConnections(space);}finally{space.lock.unlock();}}
 }
 public Program program(String permit,String task)throws IOException{
  var type=tasks.authorized(permit,task).type();if(!Set.of("java","python").contains(type))throw new IllegalArgumentException("Esta tarea no admite conexión desde programas.");
  String script=initialScript(task);requireScript(script);Space w=space(permit,task);
  if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}
  boolean success=false;try{if(w.gone)throw new JavaWorkspaces.Gone();if(!w.ready)initialize(w,script);try(var c=client(w)){quota(c);}success=true;return new Program(w);}
  catch(SQLException e){throw new Unavailable("No se pudo preparar tu base. Revisa su estado o restablécela.");}
  finally{slots.release();if(!success)w.lock.unlock();}
 }
 private void killOwnConnections(Space w){
  try(var c=client(w);var s=c.createStatement()){
   long self;try(var r=s.executeQuery("SELECT CONNECTION_ID()")){if(!r.next())return;self=r.getLong(1);}
   var ids=new ArrayList<Long>();try(var r=s.executeQuery("SHOW PROCESSLIST")){while(r.next())if(w.user.equals(r.getString("User"))&&r.getLong("Id")!=self)ids.add(r.getLong("Id"));}
   for(long id:ids)try{s.execute("KILL CONNECTION "+id);}catch(SQLException ignored){}
  }catch(SQLException e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudieron comprobar las conexiones SQL residuales de una ejecución.");}
 }
 public SqlDiagram.Schema diagram(String permit,String task)throws IOException{
  var t=tasks.authorized(permit,task);if(!(t.type().equals("sql")&&t.resources().diagram()||t.type().equals("spring")&&t.resources().database()))throw new IllegalArgumentException("El diagrama no está activado.");
  return inspectSchema(permit,task);
 }
 public SqlDiagram.Schema sqlSchema(String permit,String task)throws IOException{var t=tasks.authorized(permit,task);if(!t.type().equals("sql")||!t.resources().tables())throw new IllegalArgumentException("Tablas disponibles no está activado.");return inspectSchema(permit,task);}
 public SqlDiagram.Schema databaseSchema(String permit,String task)throws IOException{
  requireProgramDatabase(task);return inspectSchema(permit,task);
 }
 private void requireProgramDatabase(String task)throws IOException{if(!Set.of("java","python").contains(tasks.get(task).type()))throw new IllegalArgumentException("Tipo no válido.");tasks.requireDatabase(task);}
 private SqlDiagram.Schema inspectSchema(String permit,String task)throws IOException{
  String script=initialScript(task);requireScript(script);Space w=space(permit,task);if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}
  try{if(w.gone)throw new JavaWorkspaces.Gone();if(!w.ready)initialize(w,script);try(var c=client(w)){return SqlDiagram.read(c);}}
  catch(SQLException e){throw new Unavailable("No se pudo leer el diagrama de tu base.");}finally{w.lock.unlock();slots.release();}
 }
 private String initialScript(String task)throws IOException{
  var definition=tasks.get(task);
  if(definition.type().equals("sql")&&Boolean.FALSE.equals(definition.resources().initialResource()))return "";
  String value=tasks.script(task);
  if(value==null&&(definition.type().equals("spring")||
    definition.type().equals("sql")&&definition.resources().initialResource()==null))return "";
  return value;
 }
 public final class SpringAccess implements AutoCloseable {
  private final Space space;private final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();private SpringAccess(Space w){space=w;}
  Map<String,String> environment(){return Map.of("AULA_DB_HOST","127.0.0.1","AULA_DB_PORT","13306","AULA_DB_NAME",space.db,"AULA_DB_USER",space.user,"AULA_DB_PASSWORD",space.password,"AULA_DB_URL","jdbc:mysql://127.0.0.1:13306/"+space.db+"?connectTimeout=3000&socketTimeout=5000&sslMode=DISABLED&allowPublicKeyRetrieval=true&allowLoadLocalInfile=false&characterEncoding=UTF-8");}
  @Override public String toString(){return "SpringAccess[credenciales privadas]";}
  @Override public void close(){if(!closed.compareAndSet(false,true))return;space.lock.lock();try{if(!space.gone)killOwnConnections(space);space.springActive=false;}finally{space.lock.unlock();}}
 }
 public SpringAccess spring(String permit,String task)throws IOException{
  tasks.require(task,"spring");String script=initialScript(task);Space w=space(permit,task);if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}
  try{if(w.gone)throw new JavaWorkspaces.Gone();if(w.springActive)throw new Busy();if(!w.ready)initialize(w,script);try(var c=client(w)){quota(c);}w.springActive=true;return new SpringAccess(w);}
  catch(SQLException e){throw new Unavailable("No se pudo preparar tu base para Spring. Revisa MySQL o restablece la base con la instancia detenida.");}finally{w.lock.unlock();slots.release();}
 }
 public record Page(List<String> columns,List<List<String>> rows,int page,boolean more,boolean truncated){}
 public Page springRows(String permit,String task,String table,int page)throws IOException{
  tasks.require(task,"spring");tasks.requireDatabase(task);return inspectRows(permit,task,table,page);
 }
 public Page databaseRows(String permit,String task,String table,int page)throws IOException{requireProgramDatabase(task);return inspectRows(permit,task,table,page);}
 private Page inspectRows(String permit,String task,String table,int page)throws IOException{
  String selected=SqlPolicy.table(table);if(page<0||page>200)throw new IllegalArgumentException("Página no válida (0–200).");String script=initialScript(task);Space w=space(permit,task);if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}
  try{if(w.gone)throw new JavaWorkspaces.Gone();if(!w.ready)initialize(w,script);try(var c=client(w)){quota(c);if(!SqlService.tables(c).contains(selected))throw new IllegalArgumentException("La tabla no pertenece a tu base.");var schema=SqlDiagram.read(c);var t=schema.tables().stream().filter(x->x.name().equals(selected)).findFirst().orElseThrow();var pk=t.keys().stream().filter(SqlDiagram.Key::primary).findFirst();var order=pk.isPresent()?pk.get().columns():List.of(t.columns().get(0).name());String sort=String.join(",",order.stream().map(n->"`"+SqlPolicy.table(n)+"`").toList());
   try(var q=c.createStatement(ResultSet.TYPE_FORWARD_ONLY,ResultSet.CONCUR_READ_ONLY)){q.setQueryTimeout(5);q.setMaxRows(51);try(var result=q.executeQuery("SELECT * FROM `"+selected+"` ORDER BY "+sort+" LIMIT 51 OFFSET "+(page*50))){var data=SqlService.collect(result,0);boolean more=data.rows().size()>50;return new Page(data.columns(),List.copyOf(data.rows().subList(0,Math.min(50,data.rows().size()))),page,more,data.truncated());}}
  }}catch(SQLException e){throw new Unavailable("No se pudieron consultar los datos. Actualiza las tablas y reintenta.");}finally{w.lock.unlock();slots.release();}
 }
 private void requireScript(String script){if(script==null)throw new Unavailable("El profesor debe cargar el script inicial de esta tarea.");}
 public Status status(String permit,String task)throws IOException{tasks.authorized(permit,task);tasks.requireDatabase(task);if(!settings.configured())return new Status(false,false,List.of(),settings.problem());String script=initialScript(task);if(script==null)return new Status(true,false,List.of(),"El profesor debe cargar el script inicial.");Space w=space(permit,task);if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}try{if(w.gone)throw new JavaWorkspaces.Gone();if(!w.ready)initialize(w,script);try(var c=client(w)){return new Status(true,true,SqlService.tables(c),"Tu copia privada está disponible.");}}catch(SQLException e){throw new Unavailable("No se pudo preparar SQL. El profesor debe revisar el instalador y el script inicial.");}finally{w.lock.unlock();slots.release();}}
 public Status reset(String permit,String task)throws IOException{String script=initialScript(task);requireScript(script);Space w=space(permit,task);if(!slots.tryAcquire())throw new Busy();if(!w.lock.tryLock()){slots.release();throw new Busy();}try{if(w.gone||!admissions.isActive(permit))throw new JavaWorkspaces.Gone();if(w.springActive)throw new Busy();initialize(w,script);try(var c=client(w)){return new Status(true,true,SqlService.tables(c),"Base restablecida. El código del editor no se ha cambiado.");}}catch(SQLException e){throw new Unavailable("No se pudo restablecer SQL. Reintenta o avisa al profesor.");}finally{w.lock.unlock();slots.release();}}
 public ScriptResult run(String permit,String task,String sql)throws IOException{
  var taskConfig=tasks.authorized(permit,task);
  tasks.require(task,"sql");
  List<String> statements=StudentSqlPolicy.script(sql,Boolean.TRUE.equals(taskConfig.resources().procedures()));
  String script=initialScript(task);requireScript(script);
  Space w=space(permit,task);
  if(!slots.tryAcquire())throw new Busy();
  if(!w.lock.tryLock()){slots.release();throw new Busy();}
  List<StatementResult> results=new ArrayList<>();
  boolean completed=true;
  try{
   if(w.gone)throw new JavaWorkspaces.Gone();
   if(!w.ready)initialize(w,script);
   try(var connection=client(w)){
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
    int totalChars=0;
    for(int i=0;i<statements.size();i++){
     int number=i+1;
     if(!admissions.isActive(permit)||w.gone)throw new JavaWorkspaces.Gone();
     try(var statement=connection.createStatement(ResultSet.TYPE_FORWARD_ONLY,ResultSet.CONCUR_READ_ONLY)){
      if(System.nanoTime()>deadline)throw new SQLException("El script supera 30 segundos.");
      statement.setQueryTimeout(5);statement.setMaxRows(501);statement.setFetchSize(Integer.MIN_VALUE);
      boolean query=statement.execute(statements.get(i));
      int first=results.size();
      do{
       if(query){
        // Connector/J advances streaming CALL results through getMoreResults().
        var data=SqlService.collect(statement.getResultSet(),0);
        totalChars+=data.rows().toString().length()+data.columns().toString().length();
        if(totalChars>256*1024||results.size()>=200)throw new SQLException("Límite total de resultados alcanzado.");
        results.add(new StatementResult(number,data.columns(),data.rows(),data.truncated(),-1,""));
       }else{
        int affected=statement.getUpdateCount();
        if(affected<0)break;
        if(results.size()==first)results.add(new StatementResult(number,List.of(),List.of(),false,affected,""));
       }
       if(System.nanoTime()>deadline)throw new SQLException("El script supera 30 segundos.");
       query=statement.getMoreResults();
      }while(query||statement.getUpdateCount()!=-1);
      if(results.size()==first)results.add(new StatementResult(number,List.of(),List.of(),false,0,""));
      quota(connection);
     }catch(SQLException|IllegalArgumentException ex){
      String error=ex.getMessage()==null?"Error SQL.":ex.getMessage();
      results.add(new StatementResult(number,List.of(),List.of(),false,0,error.substring(0,Math.min(1000,error.length()))));
      completed=false;break;
     }
    }
   }
   return new ScriptResult(List.copyOf(results),completed);
  }catch(SQLException e){throw new Unavailable("No se pudo conectar con tu base SQL. Comprueba los permisos del coordinador.");}
  finally{w.lock.unlock();slots.release();}
 }
 private void quota(Connection connection)throws SQLException{
  if(SqlService.tables(connection).size()>30)throw new SQLException("Máximo 30 tablas; restablece la base para continuar.");
  try(var statement=connection.createStatement()){
   statement.setQueryTimeout(5);
   try(var rows=statement.executeQuery("SELECT COALESCE(SUM(data_length+index_length),0), COUNT(CASE WHEN TABLE_TYPE='VIEW' THEN 1 END) FROM information_schema.tables WHERE table_schema=DATABASE()")){
    if(rows.next()){
     if(rows.getLong(1)>16*1024*1024)throw new SQLException("El espacio SQL supera 16 MiB; restablece la base.");
     if(rows.getInt(2)>30)throw new SQLException("Máximo 30 vistas; restablece la base.");
    }
   }
   try(var rows=statement.executeQuery("SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema=DATABASE()")){
    if(rows.next()&&rows.getInt(1)>20)throw new SQLException("Máximo 20 procedimientos; restablece la base.");
   }
  }
 }
 public void validateScript(String script)throws IOException{SqlPolicy.script(script);if(!settings.configured())throw new Unavailable(settings.problem());Space temp=new Space(settings.prefix+"v"+UUID.randomUUID().toString().replace("-","").substring(0,16),secret());if(!slots.tryAcquire())throw new Busy();try{initialize(temp,script);try(var c=client(temp)){quota(c);}}catch(SQLException e){throw new IllegalArgumentException("El script inicial no es válido en MySQL. Revisa tipos, tablas y datos.");}finally{slots.release();temp.gone=true;garbage.add(temp);clean(temp);}}
 private void remove(String permit){spaces.forEach((key,w)->{if(key.startsWith(permit+":")&&spaces.remove(key,w)){w.gone=true;garbage.add(w);cleaner.submit(()->clean(w));}});}
 private void clean(Space w){w.lock.lock();try{drop(w);garbage.remove(w);}catch(SQLException ignored){}finally{w.lock.unlock();}}
 @org.springframework.scheduling.annotation.Scheduled(fixedDelay=30000)public void retryCleanup(){for(Space w:garbage)cleaner.submit(()->clean(w));}
 private synchronized void cleanupRestart(){if(restarted)return;try(var c=settings.admin();var s=c.createStatement();var r=s.executeQuery("SHOW DATABASES")){List<String> old=new ArrayList<>();while(r.next()){String db=r.getString(1);if(db.matches(settings.prefix+"[wv][a-f0-9]{16}"))old.add(db);}for(String db:old){Space w=new Space(db,"");garbage.add(w);clean(w);}restarted=true;}catch(SQLException ignored){}}
 @jakarta.annotation.PreDestroy public void close(){spaces.values().forEach(w->{w.gone=true;garbage.add(w);});for(Space w:garbage)clean(w);cleaner.shutdown();}
}
