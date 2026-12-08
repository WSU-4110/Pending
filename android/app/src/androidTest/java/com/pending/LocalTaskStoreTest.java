package com.pending;

import org.junit.After;
import org.junit.Test;
import org.junit.Before;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class LocalTaskStoreTest {

    @Before
    @After
    public void  clearStorge(){
        Context cont = InstrumentationRegistry.getInstrumentation().getContext();
        List<LocalTaskStore.Task> tasks = LocalTaskStore.all(cont);
        for (LocalTaskStore.Task task: tasks) {
            LocalTaskStore.delete(cont, task.id);
        }
    }

    //Test 1+2+3: LocalTaskStore: Save and Get
    @Test
    public void saveGetTest(){
        System.out.println("Starting save and get test");
        LocalTaskStore.Task preTask = new LocalTaskStore.Task(1, "Title", "11/21/26","notes", false);
        Context cont = InstrumentationRegistry.getInstrumentation().getContext();
        LocalTaskStore.save(cont, preTask);
        LocalTaskStore.Task postTask = LocalTaskStore.get(cont, 1);
        System.out.println("LocalTaskStore: Save and Get");

        assertNotNull(postTask);
        assertEquals(preTask.id, postTask.id);
        assertEquals(preTask.title, postTask.title);
        assertEquals(preTask.date, postTask.date);
        assertEquals(preTask.notes, postTask.notes);
        assertEquals(preTask.completed, postTask.completed);

        System.out.println("Completed save and get test");

        System.out.println("LocalTaskStore: Override test");
        LocalTaskStore.Task replaceTask = new LocalTaskStore.Task(1, "New Title", "12/8/26", "New notes", true);
        LocalTaskStore.save(cont, replaceTask);
        LocalTaskStore.Task postReplaceTask = LocalTaskStore.get(cont, 1);

        assertNotNull(postReplaceTask);
        assertEquals(replaceTask.id, postReplaceTask.id);
        assertEquals(replaceTask.title, postReplaceTask.title);
        assertEquals(replaceTask.date, postReplaceTask.date);
        assertEquals(replaceTask.notes, postReplaceTask.notes);
        assertEquals(replaceTask.completed, postReplaceTask.completed);
        System.out.println("Completed Override test");

        System.out.println("LocalTaskStore: False get test");
        assertNull(LocalTaskStore.get(cont, 2));
        System.out.println("Completed False get test");

        LocalTaskStore.delete(cont, 1);
    }

    //Test 3 Delete
    @Test
    public void deleteTest(){
        Context cont = InstrumentationRegistry.getInstrumentation().getContext();
        LocalTaskStore.Task replaceTask = new LocalTaskStore.Task(1, "New Title", "12/8/26", "New notes", true);
        LocalTaskStore.save(cont, replaceTask);
        System.out.println("LocalTaskStore: Get Null and Delete");
        LocalTaskStore.delete(cont, 1);
        assertNull(LocalTaskStore.get(cont, 1));
        System.out.println("Completed Delete test");
    }

    //Test 4 Get all
    @Test
    public void getAllTest(){
        class SortbyId implements Comparator<LocalTaskStore.Task>
        {
            public int compare(LocalTaskStore.Task a, LocalTaskStore.Task b)
            {
                return (int)(a.id - b.id);
            }
        }

        Context cont = InstrumentationRegistry.getInstrumentation().getContext();
        assertEquals(0,  LocalTaskStore.all(cont).size());

        List<LocalTaskStore.Task> postTasks,
                preTasks = new ArrayList<>(List.of(
                new LocalTaskStore.Task(1, "Shoppin","11/12/26","Mall",true),
                new LocalTaskStore.Task(2, "Walkin","11/14/26","Mall2",true),
                new LocalTaskStore.Task(3, "Talkin","11/22/26","Mall4",false)
        ));

        for(int i = 0; i < preTasks.size(); i++){
            LocalTaskStore.save(cont, preTasks.get(i));
        }

        postTasks = LocalTaskStore.all(cont);
        assertEquals(postTasks.size(), preTasks.size());
        Collections.sort(postTasks, new SortbyId());
        Collections.sort(preTasks, new SortbyId());

        for(int i = 0; i < postTasks.size(); i++){
            LocalTaskStore.Task postTask = postTasks.get(i),
                    preTask = preTasks.get(i);
            System.out.printf("LocalTaskStore: Get All: %1d",i + 1);
            assertEquals(preTask.id, postTask.id);
            assertEquals(preTask.title, postTask.title);
            assertEquals(preTask.date, postTask.date);
            assertEquals(preTask.notes, postTask.notes);
            assertEquals(preTask.completed, postTask.completed);
        }
    }
}
