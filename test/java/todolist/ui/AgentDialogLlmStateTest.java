package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import todolist.agent.TaskAgent;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;

class AgentDialogLlmStateTest {

    @Test
    void editingTheInputClearsThePlanAndMakesAnInFlightLlmResultStale() throws Exception {
        TaskService service = new TaskService(new InMemoryTaskRepository());
        try {
            TaskAgent agent = new TaskAgent(service);
            TaskAgent.Plan request = agent.propose("这句话还没有被理解");
            assertNotNull(request);
            assertFalse(AgentDialog.isStaleLlmResult(request, request, "同一句", "同一句"));
            assertTrue(AgentDialog.isStaleLlmResult(request, null, "同一句", "同一句"),
                    "文档监听器会在任何编辑时清空 plan（即使 trim 后文字相同）");
            assertTrue(AgentDialog.isStaleLlmResult(request, request, "同一句", "改过了"));
        } finally {
            service.shutdown();
        }
    }
}
