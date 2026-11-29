package com.epam_final_project.service;

import com.epam_final_project.dao.TrainingTypeDao;
import com.epam_final_project.domain.TrainingType;
import com.epam_final_project.dto.trainingtype.response.TrainingTypeResponseDto;
import com.epam_final_project.mapper.TrainingTypeMapper;
import com.epam_final_project.service.impl.TrainingTypeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TrainingTypeServiceImplTest {

    @Mock
    private TrainingTypeDao trainingTypeDao;

    @Mock
    private TrainingTypeMapper trainingTypeMapper;

    private TrainingTypeServiceImpl trainingTypeService;

    private TrainingType trainingType1;
    private TrainingType trainingType2;
    private TrainingTypeResponseDto responseDto1;
    private TrainingTypeResponseDto responseDto2;

    @BeforeEach
    public void setUp() {
        trainingTypeService = new TrainingTypeServiceImpl(trainingTypeDao);
        trainingTypeService.setTrainingTypeMapper(trainingTypeMapper);

        trainingType1 = new TrainingType("Strength Training");
        trainingType2 = new TrainingType("Cardio Training");

        responseDto1 = new TrainingTypeResponseDto("Strength Training", 1);
        responseDto2 = new TrainingTypeResponseDto("Cardio Training", 2);
    }

    @Test
    public void selectTrainingType_shouldReturnTrainingType_whenExists() {
        // Arrange
        when(trainingTypeDao.findById(1)).thenReturn(Optional.of(trainingType1));

        // Act
        Optional<TrainingType> result = trainingTypeService.selectTrainingType(1);

        // Assert
        assertTrue(result.isPresent());
        assertEquals("Strength Training", result.get().getTrainingTypeName());
        verify(trainingTypeDao).findById(1);
    }

    @Test
    public void selectTrainingType_shouldReturnEmpty_whenNotExists() {
        // Arrange
        when(trainingTypeDao.findById(999)).thenReturn(Optional.empty());

        // Act
        Optional<TrainingType> result = trainingTypeService.selectTrainingType(999);

        // Assert
        assertTrue(result.isEmpty());
        verify(trainingTypeDao).findById(999);
    }

    @Test
    public void getAllTrainingTypes_shouldReturnMappedList() {
        // Arrange
        List<TrainingType> trainingTypes = Arrays.asList(trainingType1, trainingType2);
        when(trainingTypeDao.findAll()).thenReturn(trainingTypes);
        when(trainingTypeMapper.toDto(trainingType1)).thenReturn(responseDto1);
        when(trainingTypeMapper.toDto(trainingType2)).thenReturn(responseDto2);

        // Act
        List<TrainingTypeResponseDto> result = trainingTypeService.getAllTrainingTypes();

        // Assert
        assertEquals(2, result.size());
        assertEquals("Strength Training", result.get(0).trainingTypeName());
        assertEquals("Cardio Training", result.get(1).trainingTypeName());
        verify(trainingTypeDao).findAll();
        verify(trainingTypeMapper).toDto(trainingType1);
        verify(trainingTypeMapper).toDto(trainingType2);
    }

    @Test
    public void getAllTrainingTypes_shouldReturnEmptyList_whenNoTrainingTypes() {
        // Arrange
        when(trainingTypeDao.findAll()).thenReturn(List.of());

        // Act
        List<TrainingTypeResponseDto> result = trainingTypeService.getAllTrainingTypes();

        // Assert
        assertTrue(result.isEmpty());
        verify(trainingTypeDao).findAll();
        verify(trainingTypeMapper, never()).toDto(any());
    }
}