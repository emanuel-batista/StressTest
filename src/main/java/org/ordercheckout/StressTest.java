package org.ordercheckout;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class StressTest {

    // --- Configurações do Teste ---
    private static final int NUMERO_DE_USUARIOS_SIMULTANEOS = 50;
    private static final int REQUISICOES_POR_USUARIO = 10;
    private static final String URL_ALVO = "http://localhost:3000/usuarios";
    // ---------------------------------

    // Um "record" simples para armazenar o resultado de cada requisição
    private record Resultado(long duracaoMs, int statusCode) {}

    // Fila thread-safe para coletar resultados de todos os usuários
    private static final ConcurrentLinkedQueue<Resultado> resultados = new ConcurrentLinkedQueue<>();

    // Contador thread-safe para gerar IDs únicos para o JSON
    private static final AtomicInteger idCounter = new AtomicInteger(1);

    public static void main(String[] args) throws InterruptedException {

        System.out.println("Iniciando teste de estresse...");
        System.out.printf("Alvo: %s | Usuários: %d | Requisições por Usuário: %d%n",
                URL_ALVO, NUMERO_DE_USUARIOS_SIMULTANEOS, REQUISICOES_POR_USUARIO);
        System.out.println("--------------------------------------------------");

        // 1. Cria o 'HttpClient' que será compartilhado por todas as threads
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        // 2. Cria o "pool de threads" (nossos usuários virtuais)
        ExecutorService executor = Executors.newFixedThreadPool(NUMERO_DE_USUARIOS_SIMULTANEOS);

        // 3. Cria o "portão" de largada (CountDownLatch)
        // Isso impede que os usuários comecem a "correr" antes que todos estejam prontos
        CountDownLatch portaoDeLargada = new CountDownLatch(NUMERO_DE_USUARIOS_SIMULTANEOS);

        long inicioDoTeste = System.currentTimeMillis();

        // 4. Cria e agenda as tarefas (cada tarefa é um usuário)
        for (int i = 0; i < NUMERO_DE_USUARIOS_SIMULTANEOS; i++) {

            final int userId = i; // ID do usuário (para logs, se necessário)

            executor.submit(() -> {
                try {
                    // Usuário "chega" ao portão e avisa que está pronto
                    portaoDeLargada.countDown();
                    // Usuário espera o portão abrir (quando todos estiverem prontos)
                    portaoDeLargada.await();

                    // Portão abriu! Começa a executar as requisições
                    for (int j = 0; j < REQUISICOES_POR_USUARIO; j++) {

                        // Cria um corpo JSON único para cada requisição POST
                        int uniqueId = idCounter.getAndIncrement();
                        String jsonBody = String.format(
                                "{\"id\": %d, \"nome\": \"Usuario_Teste_%d\", \"email\": \"user%d@teste.com\"}",
                                uniqueId, uniqueId, uniqueId
                        );

                        // Constrói a requisição
                        HttpRequest request = HttpRequest.newBuilder()
                                .uri(URI.create(URL_ALVO))
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                                .build();

                        // Marca o tempo de início
                        long reqInicio = System.nanoTime();

                        // Envia a requisição
                        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

                        // Marca o tempo de fim
                        long reqFim = System.nanoTime();

                        // Calcula a duração em milissegundos
                        long duracaoMs = (reqFim - reqInicio) / 1_000_000;

                        // Salva o resultado
                        resultados.add(new Resultado(duracaoMs, response.statusCode()));
                    }

                } catch (Exception e) {
                    System.err.println("Erro no usuário " + userId + ": " + e.getMessage());
                    resultados.add(new Resultado(-1, 500)); // Registra como erro
                }
            });
        }

        // 5. Desliga o executor (não aceita novas tarefas) e espera
        executor.shutdown();
        while (!executor.isTerminated()) {
            Thread.sleep(100); // Espera todas as tarefas terminarem
        }

        long fimDoTeste = System.currentTimeMillis();
        long duracaoTotalMs = fimDoTeste - inicioDoTeste;

        System.out.println("Teste finalizado.");
        System.out.println("--------------------------------------------------");

        // 6. Analisa e imprime os resultados
        analisarResultados(duracaoTotalMs);
    }

    private static void analisarResultados(long duracaoTotalMs) {
        System.out.println("📊 Relatório de Performance 📊\n");

        if (resultados.isEmpty()) {
            System.out.println("Nenhuma requisição foi registrada.");
            return;
        }

        // Filtra sucessos e erros
        List<Resultado> sucessos = resultados.stream()
                .filter(r -> r.statusCode() >= 200 && r.statusCode() < 300)
                .collect(Collectors.toList());

        List<Resultado> erros = resultados.stream()
                .filter(r -> r.statusCode() >= 300 || r.statusCode() < 0)
                .collect(Collectors.toList());

        // Pega as durações para calcular percentis
        List<Long> duracoes = sucessos.stream()
                .map(Resultado::duracaoMs)
                .sorted()
                .collect(Collectors.toList());

        System.out.printf("Tempo Total do Teste: %.2f segundos%n", duracaoTotalMs / 1000.0);
        System.out.printf("Total de Requisições: %d%n", resultados.size());

        // Vazão (Throughput)
        double throughput = (double) resultados.size() / (duracaoTotalMs / 1000.0);
        System.out.printf("Vazão (Requisições/seg): %.2f%n", throughput);

        System.out.println("---");

        // Métricas de Sucesso
        System.out.printf("Requisições com Sucesso: %d%n", sucessos.size());

        if (!duracoes.isEmpty()) {
            // Média, Mín, Máx
            long min = duracoes.get(0);
            long max = duracoes.get(duracoes.size() - 1);
            double avg = duracoes.stream().mapToLong(Long::longValue).average().orElse(0.0);

            System.out.printf("Tempo de Resposta (Sucesso):%n");
            System.out.printf("  Média: %.2f ms%n", avg);
            System.out.printf("  Mín:   %d ms%n", min);
            System.out.printf("  Máx:   %d ms%n", max);

            // Percentis (a métrica mais importante!)
            long p90 = duracoes.get((int) (duracoes.size() * 0.90));
            long p95 = duracoes.get((int) (duracoes.size() * 0.95));
            long p99 = duracoes.get((int) (duracoes.size() * 0.99));

            System.out.printf("  P90 (90%% foram mais rápidos que): %d ms%n", p90);
            System.out.printf("  P95 (95%% foram mais rápidos que): %d ms%n", p95);
            System.out.printf("  P99 (99%% foram mais rápidos que): %d ms%n", p99);
        }

        // Métricas de Erro
        System.out.printf("Requisições com Erro: %d%n", erros.size());
        double taxaDeErro = (double) erros.size() / resultados.size() * 100.0;
        System.out.printf("Taxa de Erro: %.2f%%%n", taxaDeErro);
    }
}