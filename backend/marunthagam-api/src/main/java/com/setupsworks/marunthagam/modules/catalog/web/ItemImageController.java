package com.setupsworks.marunthagam.modules.catalog.web;

import java.io.IOException;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImageContent;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImagesResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemImageService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Photos of a medicine (CAT-13). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items/{itemId}/images")
@Tag(name = "Medicine photos", description = "JPEG or PNG photos of a medicine.")
class ItemImageController {

    private final ItemImageService service;

    ItemImageController(ItemImageService service) {
        this.service = service;
    }

    @Operation(summary = "The photos of a medicine, main photo first, with the limits")
    @ApiResponse(responseCode = "200", description = "The photos and the limits")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's)")
    @RequiresPermission("catalog.item.view")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    ItemImagesResponse listImages(@PathVariable UUID itemId) {
        return service.list(itemId);
    }

    @Operation(summary = "Add a photo (multipart field file)", description = "JPEG or PNG, found from the bytes. "
            + "The size and the number of photos are limited by configuration.")
    @ApiResponse(responseCode = "201", description = "Added at the end of the list")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "422", description = "CATALOG_IMAGE_LIMIT")
    @RequiresPermission("catalog.item.manage")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemImageResponse> addImage(@PathVariable UUID itemId, @RequestParam("file") MultipartFile file) {
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FILES_TYPE_NOT_ALLOWED", "We couldn't read that file.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(itemId, file.getOriginalFilename(), bytes));
    }

    @Operation(summary = "One photo's bytes")
    @ApiResponse(responseCode = "200", description = "The image (image/jpeg or image/png)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_IMAGE_NOT_FOUND (also another tenant's)")
    @RequiresPermission("catalog.item.view")
    @GetMapping(path = "/{imageId}/content")
    ResponseEntity<byte[]> imageContent(@PathVariable UUID itemId, @PathVariable UUID imageId) {
        ItemImageContent c = service.content(itemId, imageId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(c.contentType()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(c.bytes());
    }

    @Operation(summary = "Remove a photo from a medicine")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND, CATALOG_IMAGE_NOT_FOUND")
    @RequiresPermission("catalog.item.manage")
    @DeleteMapping("/{imageId}")
    ResponseEntity<Void> removeImage(@PathVariable UUID itemId, @PathVariable UUID imageId) {
        service.remove(itemId, imageId);
        return ResponseEntity.noContent().build();
    }
}
