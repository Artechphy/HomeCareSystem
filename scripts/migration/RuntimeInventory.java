import java.util.TreeSet;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.apache.ibatis.session.SqlSessionFactory;

/** Inventory of actually registered application handlers, beans and MyBatis mappers. */
public class RuntimeInventory {
    public static void main(String[] args) throws Exception {
        try (var context = new SpringApplicationBuilder(Class.forName(args[0]))
                .run("--server.address=127.0.0.1", "--server.port=0",
                        "--homecare.m3.scheduler-enabled=false", "--homecare.m2.billing-scan-ms=3600000")) {
            var lines = new TreeSet<String>();
            var handlers = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
            handlers.getHandlerMethods().forEach((mapping, method) -> {
                if (method.getBeanType().getName().startsWith("com.homecare.")) {
                    lines.add("ROUTE " + mapping + " " + method.getBeanType().getName() + "#" + method.getMethod().getName());
                }
            });
            for (String name : context.getBeanDefinitionNames()) {
                var type = context.getType(name, false);
                if (type != null && type.getName().startsWith("com.homecare.")) {
                    lines.add("BEAN " + name + " " + type.getName().split("\\$\\$")[0]);
                }
            }
            var config = context.getBean(SqlSessionFactory.class).getConfiguration();
            config.getMapperRegistry().getMappers().forEach(type -> lines.add("MAPPER " + type.getName()));
            config.getMappedStatementNames().stream().filter(name -> name.startsWith("com.homecare.")).forEach(name -> lines.add("STATEMENT " + name));
            lines.forEach(line -> System.out.println("INVENTORY " + line));
        }
    }
}
