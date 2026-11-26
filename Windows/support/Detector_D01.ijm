// Slice-wise nuclear detection, physical-scale preprocessing, and 3D linking.
// Called by the NucRec3D launcher; use the launcher to process an image.
var nrZoom="unknown", nrAcquisitionBits=0, nrAcquisitionMax=0;
var nrBitsMode="Auto per CZI", nrManualBits=0, nrBitsEvidence="", nrBitsSelection="", nrOpticsEvidence="";
var nrCalibrationWarning="";
var nrObjectiveModel="unknown", nrObjectiveMagnification="unknown", nrObjectiveNA="unknown";
var nrRefXYUm=0.13, nrRefZUm=0.3684553675038404;

var nrDetectionBlurSigmaUm=0.2;
var nrLocalNormEnabled=true, nrLocalBlockUm=16.8688928704, nrLocalGamma=0.7;
var nrArgs=split(getArgument(),"\t");
if(nrArgs.length!=4)exit("Internal detector requires package, input, output root, normalized input.");
var nrPackageRoot=nrArgs[0];
if(!File.exists(nrPackageRoot+"support/sl3d-v2.jar"))nrPackageRoot=getDirectory("Select NucRec3D platform folder containing support");
if(!File.exists(nrPackageRoot+"support/sl3d-v2.jar"))exit("NucRec3D support folder is missing.");

function windowTitleExists(title) {
    list = getList("window.titles");
    for (i = 0; i < list.length; i++) {
        if (list[i] == title) return true;
    }
    return false;
}

function getChannelWindow(titles, chIndex) {
    targetA = "C=" + (chIndex - 1);
    targetB = "C" + chIndex + "-";  
    targetC = "Channel " + chIndex;
    for (i=0; i<titles.length; i++) {
        t = titles[i];
        if (indexOf(t, targetA) >= 0) return t;
        if (indexOf(t, targetB) >= 0) return t;
        if (startsWith(t, targetB)) return t;
        if (indexOf(t, targetC) >= 0) return t;
    }
    if(chIndex==1 && titles.length==1) return titles[0];
    return "";
}

function applyCurrentVoxelCalibration() {
    calUnit = unit;
    if (calUnit == "") calUnit = "micron";
    if (pw > 0 && ph > 0 && pd > 0) {
        setVoxelSize(pw, ph, pd, calUnit);
    }
}

function saveCurrentImageWithVoxelCalibration(outPath) {
    applyCurrentVoxelCalibration();
    saveAs("Tiff", outPath);
}

function getTimeStamp() {
    getDateAndTime(year, month, dayOfWeek, dayOfMonth, hour, minute, second, msec);
    month = month + 1;
    strMonth = "" + month; if (month < 10) strMonth = "0" + month;
    strDay   = "" + dayOfMonth; if (dayOfMonth < 10) strDay = "0" + dayOfMonth;
    strHour  = "" + hour; if (hour < 10) strHour = "0" + hour;
    strMin   = "" + minute; if (minute < 10) strMin = "0" + minute;
    return "" + year + strMonth + strDay + "_" + strHour + strMin;
}

function restoreMacroDialogDir() {
    if (macroDirForDialog != "" && File.exists(macroDirForDialog)) File.setDefaultDir(macroDirForDialog);
}

function exitAfterRestoringMacroDir(message) {
    restoreMacroDialogDir();
    exit(message);
}

function appendBatchStatus(file, status, message, nucleiCount, nsCount, outDirPath) {
    if (isBatch && batchStatusCsvPath != "") {
        File.append(file + "," + status + "," + message + "," + nucleiCount + "," + nsCount + "," + outDirPath, batchStatusCsvPath);
    }
}

function getFirstFile(dir, ext) {
    list=getFileList(dir);
    for(i=0;i<list.length;i++) if(!File.isDirectory(dir+list[i]) && endsWith(toLowerCase(list[i]),toLowerCase(ext))) return dir+list[i];
    return "";
}

function clamp01(v) {
    if (v < 0) return 0;
    if (v > 1) return 1;
    return v;
}

function clampValue(v, minV, maxV) {
    if (v < minV) return minV;
    if (v > maxV) return maxV;
    return v;
}

run("Select None");
run("Remove Overlay");
if (isOpen("ROI Manager")) { selectWindow("ROI Manager"); run("Close"); }

setBatchMode(true);
run("Options...", "iterations=1 count=1 black edm=8-bit");
macroDirForDialog=nrPackageRoot;lastDataDirForDialog=nrPackageRoot;
isBatch=false;suffix=".tif";inputFile=nrArgs[1];inputDir=File.getParent(inputFile)+File.separator;
fileNameOnly=File.getName(inputFile);testFile=inputFile;outputDir=inputDir;
chCount=1;selNuc=1;nrLocalNormEnabled=true;nrLocalBlockUm=16.8688928704;nrLocalGamma=0.7;

// Fixed physical-scale segmentation settings.
minVolNucUm3=25; giantNucVolUm3=800; giantNucSphCutoff=0.22;
sdBlurSigma=nrDetectionBlurSigmaUm/nrRefXYUm; sdProbThresh=0.75; nrLowProbability=0.50; sdNmsThresh=0.30;
sdPercentileBottom=0.5; sdPercentileTop=99.8; sdNTiles=8;
sdMinAreaUm2=12; sdPreLinkMinSliceAreaUm2=3; sdMin3DMaxSliceAreaUm2=8; sdMin3DZSliceCount=2;
sdMinShortAxisUm=2.2; sdMaxAspectRatio=5.5; sdGiantAreaUm2=180;
nucRepairRadius=0; excludeMergedNuclei=false; strZEdge="None (Keep all Z-edge nuclei)";
pseudo3DNuclei=true; sdSliceBlurSigma=sdBlurSigma; sdLinkMinOverlapPx=8; sdLinkMaxCentroidShiftUm=5.0;
useQuantMaskAreaCorrection=true; quantMaskAreaCorrectionFactor=1.0;
save3DMapTiff=false; save3DLabelQC=true; saveNucQC=false; nrSaveMaps=true;
channelNameDisplay=newArray(chCount+1); channelNameSafe=newArray(chCount+1);
for(i=0;i<=chCount;i++){channelNameDisplay[i]="";channelNameSafe[i]="";}
for(i=1;i<=chCount;i++){channelNameDisplay[i]="C"+i;channelNameSafe[i]="C"+i;}

timeStamp=getTimeStamp();runOutputDir=nrArgs[2];
if(File.exists(runOutputDir))exit("Detector attempt folder already exists: "+runOutputDir);
File.makeDirectory(runOutputDir);
batchStatusCsvPath="";
if(isBatch){batchStatusCsvPath=runOutputDir+"Batch_File_Status.csv";File.saveString("File,Status,Message,Valid_Nuclei,Unused,Output_Folder\n",batchStatusCsvPath);}

nrLinkSource=nrEmbeddedLink();
nrQuantSource=File.openAsString(nrPackageRoot+"support/native_bridge.js")+nrEmbeddedQuant();
nrBitsMode="Auto per CZI"; nrManualBits=0;
if(nrLowProbability<=0||nrLowProbability>sdProbThresh||sdProbThresh>=1) exit("Require 0 < candidate <= anchor < 1.");

if(!isBatch) {
    processFile(inputDir,fileNameOnly);
    call("java.lang.System.gc");
} else processFolder(inputDir);

restoreMacroDialogDir();

function processFolder(dir) {
    nrFiles=getFileList(dir);
    for(nrFileIndex=0;nrFileIndex<nrFiles.length;nrFileIndex++) {
        if (!File.isDirectory(dir+nrFiles[nrFileIndex]) && endsWith(toLowerCase(nrFiles[nrFileIndex]),toLowerCase(suffix))) {
            processFile(dir,nrFiles[nrFileIndex]);
            call("java.lang.System.gc");
        }
    }
}

// Read and validate a calibrated nuclear volume.
function processFile(dir,file) {
     
    run("Close All"); run("Select None"); run("Remove Overlay");
    dotIndex=lastIndexOf(file,"."); if(dotIndex>0) stem=substring(file,0,dotIndex); else stem=file;
    fileOutDir=runOutputDir+stem+File.separator; if(!File.exists(fileOutDir)) File.makeDirectory(fileOutDir);
    inputLower=toLowerCase(file); inputIsCZI=endsWith(inputLower,".czi");
    if(inputIsCZI) {
        nrResolveFileBits(dir+file);
        if(nrAcquisitionBits==0){
            File.saveString("FAILED: CZI acquisition bit depth could not be resolved from metadata.\n\n"+nrBitsEvidence+"\n",fileOutDir+"FAILED.txt");
            
            appendBatchStatus(file,"FAILED","CZI acquisition bit depth unresolved",0,0,fileOutDir); return;
        }
    } else {
        nrZoom="not applicable"; nrObjectiveModel="not provided"; nrObjectiveMagnification="not provided"; nrObjectiveNA="not provided";
        nrOpticsEvidence="OME-TIFF/TIFF input: spatial calibration is read from the imported image metadata.";
        nrBitsEvidence="OME-TIFF/TIFF segmentation input: stored pixel type is recorded after import; acquisition bit depth is not required because StarDist input is normalized.";
        nrBitsSelection="Stored pixel type of segmentation input";
    }
    run("Bio-Formats Importer","open=["+dir+file+"] autoscale color_mode=Default view=Hyperstack stack_order=XYCZT split_channels");
    titles=getList("image.titles"); blue=getChannelWindow(titles,selNuc);
    if(blue==""){File.saveString("FAILED: nucleus channel not found.\n",fileOutDir+"FAILED.txt");appendBatchStatus(file,"FAILED","Nucleus channel not found",0,0,fileOutDir);return;}
    selectWindow(blue);
    if(!inputIsCZI) {
        nrAcquisitionBits=bitDepth();
        if(nrAcquisitionBits!=8 && nrAcquisitionBits!=16 && nrAcquisitionBits!=24 && nrAcquisitionBits!=32) nrAcquisitionBits=0;
        nrAcquisitionMax=0; if(nrAcquisitionBits==8) nrAcquisitionMax=255; if(nrAcquisitionBits==16) nrAcquisitionMax=65535;
    }
    getVoxelSize(pw,ph,pd,unit); getDimensions(width,height,channelsInImage,slices,frames);
    calibrationError=nrCheckCalibration(pw,ph,pd,unit,frames,slices);
    if(calibrationError!=""){File.saveString("FAILED: "+calibrationError+"\n",fileOutDir+"FAILED.txt");appendBatchStatus(file,"FAILED",calibrationError,0,0,fileOutDir);run("Close All");return;}
    nrModelWidth=maxOf(1,round(width*pw/nrRefXYUm));
    nrModelHeight=maxOf(1,round(height*ph/nrRefXYUm));
    calibrationWarningForReport="none"; if(nrCalibrationWarning!="") calibrationWarningForReport=nrCalibrationWarning;
    File.saveString("Macro_version=2.3.1\nRuntime=Fiji_JVM_only\nLabel_format=uint16_ImageJ_TIFF\nXY_border_policy=Keep\nLink_engine=NR_LINK_V0_6\nStrong_blur_sigma="+sdSliceBlurSigma+"\nDetection_blur_sigma_um="+nrDetectionBlurSigmaUm+"\nDetection_reference_XY_um="+nrRefXYUm+"\nTerminal_engine=SL3D_TERMINAL_V1\nCap_engine=SL3D_RAW_CAP_V1\nCap_parent_retained_fraction=0.95\nCap_contrast_fraction=0.25\nTerminal_core_um=0.65\nTerminal_background_um=0.8\nTerminal_endpoint_fraction=0.25\nTerminal_confirm_slices=2\nTerminal_reference=Automatic_separated_pair\nFork_join_max_overlap_slices=4\nFork_join_max_span_um=1.2\nFork_join_max_gap_um=0.6\nFork_join_min_joint_IoU=0.45\nFork_join_min_joint_coverage=0.70\nFork_join_max_area_ratio=2\nFork_join_max_centroid_shift_um=3\nInput="+dir+file+"\nNucleus_channel=C"+selNuc+"\nObjective="+nrObjectiveModel+"\nNominal_magnification="+nrObjectiveMagnification+"\nObjective_NA="+nrObjectiveNA+"\nDigital_zoom="+nrZoom+"\nAcquisition_bits="+nrAcquisitionBits+"\nBit_depth_selection="+nrBitsSelection+"\nXY_um="+pw+","+ph+"\nZ_um="+pd+"\nCalibration_warning="+calibrationWarningForReport+"\nModel_XY_dimensions="+nrModelWidth+","+nrModelHeight+"\nLocal_normalization="+nrLocalNormEnabled+"\nLocal_width_um="+nrLocalBlockUm+"\nLocal_gamma="+nrLocalGamma+"\nLocal_engine=SL3D_JAVA_LOCAL_PERCENTILE_V1\nBoundary_intensity_source=original_raw\nAnchor_probability="+sdProbThresh+"\nCandidate_probability="+nrLowProbability+"\n\n"+nrOpticsEvidence+"\n\n"+nrBitsEvidence+"\n",fileOutDir+"SL3D_Settings.txt");
    voxelVol = pw * ph * pd;
    if (voxelVol > 0) { minSizeVoxels = minVolNucUm3 / voxelVol; } else { minSizeVoxels = minVolNucUm3; }
    if (minSizeVoxels < 1) minSizeVoxels = 1;
    selectWindow(blue); run("Select None");

    useStarDist2D = true;
    pseudo3DNuclei = true;

        selectWindow(blue);
        rename("Nuc_Raw");
        if(nrArgs[3]!="-") {
            open(nrArgs[3]);rename("Nuc_Detection_LocalNorm");applyCurrentVoxelCalibration();
        } else if(nrLocalNormEnabled)nrPrepareDetectionCopy();

        newImage("Map_Nuc_SliceLabels", "16-bit black", width, height, slices);
        sliceLabelStackID = getImageID();
        newImage("NR_High_SliceLabels","16-bit black",width,height,slices);
        nrHighStackID=getImageID();

        maxRawObjects = slices * 10000 + 1;
        sliceOffset = newArray(slices + 1);
        sliceMaxLabel = newArray(slices + 1);
        rawArea = newArray(maxRawObjects);
        rawSumX = newArray(maxRawObjects);
        rawSumY = newArray(maxRawObjects);
        rawCentX = newArray(maxRawObjects);
        rawCentY = newArray(maxRawObjects);
        rawMinX = newArray(maxRawObjects);
        rawMinY = newArray(maxRawObjects);
        rawMaxX = newArray(maxRawObjects);
        rawMaxY = newArray(maxRawObjects);
        rawGlobalID = newArray(maxRawObjects);
        rawClaimedAtZ = newArray(maxRawObjects);
        totalRawLabels = 0;
        preLinkSmallSliceLabelCount = 0;
        preLinkMinSliceAreaPx = sdPreLinkMinSliceAreaUm2 / (pw * ph);
        if (preLinkMinSliceAreaPx < 1) preLinkMinSliceAreaPx = 1;

        setBatchMode(true);
        for (z = 1; z <= slices; z++) {
            
            if(nrLocalNormEnabled)selectWindow("Nuc_Detection_LocalNorm");else selectWindow("Nuc_Raw");
            run("Duplicate...", "title=Nuc_SD_Slice_Source duplicate range=" + z + "-" + z);
            run("32-bit"); 
            nrResizeXY(nrModelWidth,nrModelHeight,"Bilinear");
            if (sdSliceBlurSigma > 0) run("Gaussian Blur...", "sigma=" + sdSliceBlurSigma);
            run("Enhance Contrast", "saturated=0.35 normalize");

            if (isOpen("Label Image")) { selectWindow("Label Image"); close(); }
            if (isOpen("Probability/Distance")) { selectWindow("Probability/Distance"); close(); }

            sliceTitle = getTitle();
            run("Command From Macro", "command=[de.csbdresden.stardist.StarDist2D], args=['input':'" + sliceTitle + "', 'modelChoice':'Versatile (fluorescent nuclei)', 'normalizeInput':'true', 'percentileBottom':'" + sdPercentileBottom + "', 'percentileTop':'" + sdPercentileTop + "', 'probThresh':'" + sdProbThresh + "', 'nmsThresh':'" + sdNmsThresh + "', 'outputType':'Both', 'nTiles':'" + sdNTiles + "', 'excludeBoundary':'2', 'roiPosition':'Automatic', 'verbose':'false', 'showCsbdeepProgress':'false', 'showProbAndDist':'false'], process=[false]");
            if(!isOpen("Label Image")) exit("High-threshold StarDist output missing.");
            selectWindow("Label Image");nrResizeXY(width,height,"None");run("Select All");run("Copy");
            selectImage(nrHighStackID);setSlice(z);run("Paste");run("Select None");
            selectWindow("Label Image");close();
            selectWindow(sliceTitle);
            run("Command From Macro", "command=[de.csbdresden.stardist.StarDist2D], args=['input':'" + sliceTitle + "', 'modelChoice':'Versatile (fluorescent nuclei)', 'normalizeInput':'true', 'percentileBottom':'" + sdPercentileBottom + "', 'percentileTop':'" + sdPercentileTop + "', 'probThresh':'" + nrLowProbability + "', 'nmsThresh':'" + sdNmsThresh + "', 'outputType':'Both', 'nTiles':'" + sdNTiles + "', 'excludeBoundary':'2', 'roiPosition':'Automatic', 'verbose':'false', 'showCsbdeepProgress':'false', 'showProbAndDist':'false'], process=[false]");

            if (!isOpen("Label Image")) {
                
                if (isOpen("Nuc_SD_Slice_Source")) { selectWindow("Nuc_SD_Slice_Source"); close(); }
                continue;
            }

            selectWindow("Label Image");
            nrResizeXY(width,height,"None");
            rename("Label_Image_Z");
            maxLabel = 0;
            for (y = 0; y < height; y++) {
                for (x = 0; x < width; x++) {
                    v = getPixel(x, y);
                    if (v > maxLabel) maxLabel = v;
                }
            }

            sliceOffset[z] = totalRawLabels;
            sliceMaxLabel[z] = maxLabel;
            if (totalRawLabels + maxLabel >= maxRawObjects) {
                exitAfterRestoringMacroDir("Too many slice-wise StarDist labels. Increase maxRawObjects in the macro.");
            }
            for (localID = 1; localID <= maxLabel; localID++) {
                rawID = totalRawLabels + localID;
                rawMinX[rawID] = width;
                rawMinY[rawID] = height;
                rawMaxX[rawID] = 0;
                rawMaxY[rawID] = 0;
            }

            for (y = 0; y < height; y++) {
                for (x = 0; x < width; x++) {
                    v = getPixel(x, y);
                    if (v > 0 && v <= maxLabel) {
                        rawID = totalRawLabels + v;
                        rawArea[rawID] = rawArea[rawID] + 1;
                        rawSumX[rawID] += x;
                        rawSumY[rawID] += y;
                        if (x < rawMinX[rawID]) rawMinX[rawID] = x;
                        if (x > rawMaxX[rawID]) rawMaxX[rawID] = x;
                        if (y < rawMinY[rawID]) rawMinY[rawID] = y;
                        if (y > rawMaxY[rawID]) rawMaxY[rawID] = y;
                    }
                }
            }

            for (localID = 1; localID <= maxLabel; localID++) {
                rawID = totalRawLabels + localID;
                if (rawArea[rawID] > 0 && rawArea[rawID] < preLinkMinSliceAreaPx) {
                    rawArea[rawID] = 0;
                    preLinkSmallSliceLabelCount++;
                }
                if (rawArea[rawID] > 0) {
                    rawCentX[rawID] = rawSumX[rawID] / rawArea[rawID];
                    rawCentY[rawID] = rawSumY[rawID] / rawArea[rawID];
                }
            }

            selectWindow("Label_Image_Z");
            run("Select All");
            run("Copy");
            selectImage(sliceLabelStackID);
            setSlice(z);
            run("Paste");
            run("Select None");
            totalRawLabels += maxLabel;

            if (isOpen("Label_Image_Z")) { selectWindow("Label_Image_Z"); close(); }
            if (isOpen("Probability/Distance")) { selectWindow("Probability/Distance"); close(); }
            if (isOpen("Nuc_SD_Slice_Source")) { selectWindow("Nuc_SD_Slice_Source"); close(); }
        }

        if (totalRawLabels == 0) {
            
            appendBatchStatus(file, "FAILED", "No slice-wise StarDist raw labels", 0, 0, fileOutDir);
            return;
        }

        call("java.lang.System.setProperty","codex.nr.linkout",fileOutDir);
        nrLinkConfig="var NR_LINK_CFG={low:"+sliceLabelStackID+",high:"+nrHighStackID+",sx:"+pw+",sy:"+ph+",sz:"+pd+"};\n";
        eval("script",nrLinkConfig+nrLinkSource);
        File.saveString(call("java.lang.System.getProperty","codex.nr.link.review"),fileOutDir+"SL3D_Link_Review.json");
        selectWindow("NR_Link_Mapping");
        Table.save(fileOutDir+"SL3D_Link_Mapping.csv");
        nrLinkRows=Table.size;linkedGlobalCounter=0;
        nrGroupQC=newArray(maxRawObjects);
        for(nrRow=0;nrRow<nrLinkRows;nrRow++) {
            nrRaw=round(Table.get("Raw_ID",nrRow));nrLinked=round(Table.get("Linked_ID",nrRow));
            rawGlobalID[nrRaw]=nrLinked;
            if(nrLinked>linkedGlobalCounter)linkedGlobalCounter=nrLinked;
            if(nrLinked>0)nrGroupQC[nrLinked]=Table.getString("QC",nrRow);
        }
        run("Close");
        if(linkedGlobalCounter==0) {appendBatchStatus(file,"FAILED","No anchored linked nuclei",0,0,fileOutDir);return;}
        if(nrSaveMaps) {
            selectImage(sliceLabelStackID);saveCurrentImageWithVoxelCalibration(fileOutDir+"Raw_Low_SliceLabels.tif");
            selectImage(nrHighStackID);saveCurrentImageWithVoxelCalibration(fileOutDir+"Raw_High_SliceLabels.tif");
        }
        
        nrTerminalHighPath=fileOutDir+"Raw_High_SliceLabels.tif";
        if(!nrSaveMaps) {
            nrTerminalHighPath=fileOutDir+"SL3D_Terminal_High_TEMP.tif";
            selectImage(nrHighStackID);saveCurrentImageWithVoxelCalibration(nrTerminalHighPath);
        }
        selectImage(nrHighStackID);close();

        selectImage(sliceLabelStackID);
        rename("Map_Nuc_3D");
        setBatchMode(true);
        for (z = 1; z <= slices; z++) {
            setSlice(z);
            for (y = 0; y < height; y++) {
                for (x = 0; x < width; x++) {
                    v = getPixel(x, y);
                    if (v > 0 && v <= sliceMaxLabel[z]) {
                        rawID = sliceOffset[z] + v;
                        setPixel(x, y, rawGlobalID[rawID]);
                    }
                }
            }
        }
        resetMinAndMax();
        setBatchMode(true);
        nucMapID = getImageID();

        if (saveNucQC) {
            selectImage(nucMapID);
            run("Duplicate...", "title=QC_Nuclei_PreFilter_Linked3D_Label_Source duplicate");
            run("Z Project...", "projection=[Max Intensity]");
            rename("QC_Nuclei_PreFilter_Linked3D_Label_RGB");
            run("Glasbey_on_Dark");
            run("RGB Color");
            saveAs("Tiff", fileOutDir + "QC_Nuclei_PreFilter_Linked3D_Label_RGB_" + file + ".tif");
            close();
            if (isOpen("QC_Nuclei_PreFilter_Linked3D_Label_Source")) { selectWindow("QC_Nuclei_PreFilter_Linked3D_Label_Source"); close(); }
            selectImage(nucMapID);
        }

        nucCount = linkedGlobalCounter;
        nucArrVol = newArray(nucCount); nucArrVol2DProxy = newArray(nucCount); nucArrZSliceCount = newArray(nucCount);
        nucArrSurf = newArray(nucCount); nucArrSphericity = newArray(nucCount); nucArrX = newArray(nucCount);
        nucArrY = newArray(nucCount); nucArrZ = newArray(nucCount);
        nucQuantMean = newArray(nucCount * 4); nucQuantIntDen = newArray(nucCount * 4);
        nucQuantMax = newArray(nucCount * 4); nucQuantSatFlag = newArray(nucCount * 4);
        for (q=0; q<4; q++) {
            for (i=0; i<nucCount; i++) {
                idxQ = q * nucCount + i;
                nucQuantSatFlag[idxQ] = "NA";
            }
        }
        nucArrQCFlag = newArray(nucCount);
        nucArrArea2D = newArray(nucCount);
        nucArrArea2DDetect = newArray(nucCount);
        nucArrBBoxWidth = newArray(nucCount);
        nucArrBBoxHeight = newArray(nucCount);
        nucArrShortAxis = newArray(nucCount);
        nucArrAspectRatio = newArray(nucCount);
        nucArrVolDetect = newArray(nucCount);
        nucArrVol2DProxyDetect = newArray(nucCount);
        nucArrQuantCorrectionFactor = newArray(nucCount);
        nucArrFootprint2DDetect = newArray(nucCount);
        nucArrFootprint2DQuant = newArray(nucCount);
        nucArrFootprint2DRatio = newArray(nucCount);
        voxCount = newArray(nucCount + 1);
        sumX3D = newArray(nucCount + 1);
        sumY3D = newArray(nucCount + 1);
        sumZ3D = newArray(nucCount + 1);
        minX3D = newArray(nucCount + 1);
        minY3D = newArray(nucCount + 1);
        maxX3D = newArray(nucCount + 1);
        maxY3D = newArray(nucCount + 1);
        touchesTop = newArray(nucCount);
        touchesBottom = newArray(nucCount);
        touchesXY = newArray(nucCount);
        sliceSeen3D = newArray((nucCount + 1) * (slices + 1));
        sliceVoxelCount3D = newArray((nucCount + 1) * (slices + 1));
        for (id = 1; id <= nucCount; id++) {
            minX3D[id] = width;
            minY3D[id] = height;
            maxX3D[id] = 0;
            maxY3D[id] = 0;
        }

        setBatchMode(true);
        selectImage(nucMapID);
        for (z = 1; z <= slices; z++) {
            setSlice(z);
            for (y = 0; y < height; y++) {
                for (x = 0; x < width; x++) {
                    v = getPixel(x, y);
                    if (v > 0 && v <= nucCount) {
                        voxCount[v] = voxCount[v] + 1;
                        sumX3D[v] += x;
                        sumY3D[v] += y;
                        sumZ3D[v] += z;
                        if (x < minX3D[v]) minX3D[v] = x;
                        if (x > maxX3D[v]) maxX3D[v] = x;
                        if (y < minY3D[v]) minY3D[v] = y;
                        if (y > maxY3D[v]) maxY3D[v] = y;
                        if (z == 1) touchesTop[v - 1] = true;
                        if (z == slices) touchesBottom[v - 1] = true;
                        if (x == 0 || x == width - 1 || y == 0 || y == height - 1) touchesXY[v - 1] = true;
                        sliceSeen3D[v * (slices + 1) + z] = true;
                        sliceVoxelCount3D[v * (slices + 1) + z] = sliceVoxelCount3D[v * (slices + 1) + z] + 1;
                    }
                }
            }
        }
        setBatchMode(true);

        totalMergedCandidateCount = 0;
        excludedMergedCandidateCount = 0;
        smallObjectCount = 0;
        shapeRejectCount = 0;
        minVolNucVoxels = minVolNucUm3 / (pw * ph * pd);
        if (pd <= 0) minVolNucVoxels = minVolNucUm3 / (pw * ph);
        min3DMaxSliceAreaPx = sdMin3DMaxSliceAreaUm2 / (pw * ph);
        if (min3DMaxSliceAreaPx < 1) min3DMaxSliceAreaPx = 1;
        giantNucVoxels = giantNucVolUm3 / (pw * ph * pd);
        if (pd <= 0) giantNucVoxels = giantNucVolUm3 / (pw * ph);

        statTable = "SliceLink_3D_Nuclei_Stats_" + stem;
        Table.create(statTable);
        for (id = 1; id <= nucCount; id++) {
            i = id - 1;
            maxSlicePix = 0;
            zCountForID = 0;
            for (z = 1; z <= slices; z++) {
                if (sliceSeen3D[id * (slices + 1) + z]) zCountForID++;
                sp = sliceVoxelCount3D[id * (slices + 1) + z];
                if (sp > maxSlicePix) maxSlicePix = sp;
            }

            nucArrVol[i] = voxCount[id] * pw * ph * pd;
            if (pd <= 0) nucArrVol[i] = voxCount[id] * pw * ph;
            nucArrArea2D[i] = maxSlicePix * pw * ph;
            nucArrVol2DProxy[i] = nucArrArea2D[i] * pd;
            if (pd <= 0) nucArrVol2DProxy[i] = nucArrArea2D[i];
            nucArrVolDetect[i] = nucArrVol[i];
            nucArrArea2DDetect[i] = nucArrArea2D[i];
            nucArrVol2DProxyDetect[i] = nucArrVol2DProxy[i];
            nucArrQuantCorrectionFactor[i] = 1.0;
            nucArrFootprint2DDetect[i] = 0;
            nucArrFootprint2DQuant[i] = 0;
            nucArrFootprint2DRatio[i] = 1.0;
            nucArrZSliceCount[i] = zCountForID;
            nucArrSurf[i] = 0;
            nucArrSphericity[i] = 0;
            if (voxCount[id] > 0) {
                nucArrX[i] = sumX3D[id] / voxCount[id];
                nucArrY[i] = sumY3D[id] / voxCount[id];
                nucArrZ[i] = sumZ3D[id] / voxCount[id];
            } else {
                nucArrX[i] = 0; nucArrY[i] = 0; nucArrZ[i] = 0;
            }

            bboxWidthPx = maxX3D[id] - minX3D[id] + 1;
            bboxHeightPx = maxY3D[id] - minY3D[id] + 1;
            if (bboxWidthPx < 1) bboxWidthPx = 1;
            if (bboxHeightPx < 1) bboxHeightPx = 1;
            shortAxisPx = bboxWidthPx;
            longAxisPx = bboxHeightPx;
            if (bboxHeightPx < shortAxisPx) {
                shortAxisPx = bboxHeightPx;
                longAxisPx = bboxWidthPx;
            }
            aspectRatio = longAxisPx / shortAxisPx;
            nucArrBBoxWidth[i] = bboxWidthPx * pw;
            nucArrBBoxHeight[i] = bboxHeightPx * ph;
            nucArrShortAxis[i] = shortAxisPx * ((pw + ph) / 2);
            nucArrAspectRatio[i] = aspectRatio;

            nucArrQCFlag[i] = "OK";
            if (voxCount[id] < minVolNucVoxels) nucArrQCFlag[i] = "SMALL_OBJECT_VOLUME";
            if (nucArrQCFlag[i] == "OK" && maxSlicePix < min3DMaxSliceAreaPx) nucArrQCFlag[i] = "SMALL_OBJECT_MAX_SLICE_AREA";
            if (nucArrQCFlag[i] == "OK" && zCountForID < sdMin3DZSliceCount) nucArrQCFlag[i] = "SMALL_OBJECT_Z_SLICES";
            if (nucArrQCFlag[i] == "OK" && sdMaxAspectRatio > 0 && aspectRatio > sdMaxAspectRatio) nucArrQCFlag[i] = "SHAPE_REJECT_ASPECT";
            if (nucArrQCFlag[i] == "OK" && voxCount[id] >= giantNucVoxels) nucArrQCFlag[i] = "MERGED_CANDIDATE_VOLUME";
            if (startsWith(nucArrQCFlag[i], "SMALL_OBJECT")) smallObjectCount++;
            if (startsWith(nucArrQCFlag[i], "SHAPE_REJECT")) shapeRejectCount++;
            if (nucArrQCFlag[i] != "OK" && !startsWith(nucArrQCFlag[i], "SMALL_OBJECT") && !startsWith(nucArrQCFlag[i], "SHAPE_REJECT")) totalMergedCandidateCount++;

            Table.set("Volume (micron^3)", i, nucArrVol[i], statTable);
            Table.set("Surface (micron^2)", i, nucArrSurf[i], statTable);
            Table.set("X", i, nucArrX[i], statTable);
            Table.set("Y", i, nucArrY[i], statTable);
            Table.set("Z", i, nucArrZ[i], statTable);
            Table.set("ID", i, id, statTable);
            Table.set("Nucleus_Area_2D", i, nucArrArea2D[i], statTable);
            Table.set("BBox_Width_um", i, nucArrBBoxWidth[i], statTable);
            Table.set("BBox_Height_um", i, nucArrBBoxHeight[i], statTable);
            Table.set("Short_Axis_um", i, nucArrShortAxis[i], statTable);
            Table.set("Aspect_Ratio", i, nucArrAspectRatio[i], statTable);
            Table.set("Z_Slices_Pseudo3D", i, nucArrZSliceCount[i], statTable);
            Table.set("Nucleus_QC_Flag", i, nucArrQCFlag[i], statTable);
        }

        nucValid = newArray(nucCount);
        for (i = 0; i < nucCount; i++) {
            nucValid[i] = true;
            if (startsWith(nucArrQCFlag[i], "SMALL_OBJECT") || startsWith(nucArrQCFlag[i], "SHAPE_REJECT")) {
                nucValid[i] = false;
            } else if (excludeMergedNuclei && nucArrQCFlag[i] != "OK") {
                nucValid[i] = false;
                excludedMergedCandidateCount++;
            } else {
                if (startsWith(strZEdge, "Exclude Z=1 only") && touchesTop[i]) nucValid[i] = false;
                if (startsWith(strZEdge, "Exclude Z=Max only") && touchesBottom[i]) nucValid[i] = false;
                if (startsWith(strZEdge, "Exclude if touching EITHER") && (touchesTop[i] || touchesBottom[i])) nucValid[i] = false;
                if (startsWith(strZEdge, "Exclude ONLY if piercing BOTH") && (touchesTop[i] && touchesBottom[i])) nucValid[i] = false;
            }
        }

        newNucID = newArray(nucCount + 1);
        validNucCounter = 1;
        for (i = 0; i < nucCount; i++) {
            if (nucValid[i]) newNucID[i + 1] = validNucCounter++;
            else newNucID[i + 1] = 0;
        }
        if(validNucCounter<=1) {
            File.saveString("SL3D_COMPLETE\nMacro_version=2.3.1\nNuclei=0\n",fileOutDir+"COMPLETE.txt");
            appendBatchStatus(file,"OK","No valid nuclei",0,0,fileOutDir);return;
        }
        newNucOrigIndex = newArray(validNucCounter);
        for (i = 0; i < nucCount; i++) {
            if (nucValid[i]) {
                newID = newNucID[i + 1];
                newNucOrigIndex[newID] = i;
            }
        }

        for(nrIdx=0;nrIdx<nucCount;nrIdx++) {
            nrFlag=nrGroupQC[nrIdx+1];
            if(nrFlag!="" && nrFlag!="0") {
                if(nucArrQCFlag[nrIdx]=="OK") nucArrQCFlag[nrIdx]=nrFlag;
                else nucArrQCFlag[nrIdx]=nucArrQCFlag[nrIdx]+"|"+nrFlag;
            }
        }

        setBatchMode(true);
        selectImage(nucMapID);
        for (z = 1; z <= slices; z++) {
            setSlice(z);
            for (y = 0; y < height; y++) {
                for (x = 0; x < width; x++) {
                    v = getPixel(x, y);
                    if (v > 0 && v <= nucCount) setPixel(x, y, newNucID[v]);
                }
            }
        }
        resetMinAndMax();
        setBatchMode(true);
        if (save3DMapTiff) saveAs("Tiff", fileOutDir + "Map_Nuclei_3D_Analyzed_" + file + ".tif");
        nucMapID = getImageID();
        if (save3DLabelQC) {
            selectImage(nucMapID);
            saveCurrentImageWithVoxelCalibration(fileOutDir + "QC_3D_Nuclei_DetectMask_LabelMap_" + file + ".tif");
            
        }
        nucQuantMaskID = nucMapID;

        if (useQuantMaskAreaCorrection) {

            qMaskTable = "QuantMaskStats_" + stem;
            qMaskTable = replace(qMaskTable, " ", "_");
            qMaskTable="NR_Quant_Stats";
            selectWindow("Nuc_Raw");nrRawID=getImageID();
            nrQuantConfig="var NR_Q_CFG={raw:"+nrRawID+",detect:"+nucMapID+",n:"+(validNucCounter-1)+",table:'NR_Quant_Stats',root:"+nrJSString(nrPackageRoot)+",terminalHigh:"+nrJSString(nrTerminalHighPath)+",terminalDir:"+nrJSString(fileOutDir)+"};\n";
            eval("script",nrQuantConfig+nrQuantSource);
            if(!nrSaveMaps)File.delete(nrTerminalHighPath);
            if (isOpen("Map_Nuc_QuantMask")) {
                selectWindow("Map_Nuc_QuantMask");
                nucQuantMaskID = getImageID();
                resetMinAndMax();
                if (save3DLabelQC) {
                    saveCurrentImageWithVoxelCalibration(fileOutDir + "QC_3D_Nuclei_QuantMask_LabelMap_" + file + ".tif");
                    
                }
            } else {
                
                exit("Boundary engine did not create output; stopping to avoid inconsistent quantification.");
            }
            if (windowTitleExists(qMaskTable)) {
                selectWindow(qMaskTable);
                qMaskRows = Table.size; nrAliveCount=0;
                for (qMaskRow = 0; qMaskRow < qMaskRows; qMaskRow++) {
                    newID = round(Table.get("New_ID", qMaskRow));
                    origIdx = newNucOrigIndex[newID];
                    if (origIdx >= 0 && origIdx < nucCount) {
                        qAreaPx = Table.get("Quant_Area_Px", qMaskRow);
                        qVoxels = Table.get("Quant_Voxel_Count", qMaskRow);
                        if(qVoxels<=0) {
                            nucValid[origIdx]=false;
                        } else nrAliveCount++;
                        nucArrVolDetect[origIdx]=Table.get("Detect_Voxel_Count",qMaskRow)*pw*ph*pd;
                        nucArrArea2DDetect[origIdx]=Table.get("Detect_MaxSlice_Px",qMaskRow)*pw*ph;
                        touchesXY[origIdx]=Table.get("Detect_XY_Border",qMaskRow);
                        touchesTop[origIdx]=Table.get("Detect_Z_Border",qMaskRow);
                        touchesBottom[origIdx]=0; 

                        dAreaPx = Table.get("Detect_Area_Px", qMaskRow);
                        nucArrArea2D[origIdx] = qAreaPx * pw * ph;
                        nucArrVol2DProxy[origIdx] = nucArrArea2D[origIdx] * pd;
                        if (pd <= 0) nucArrVol2DProxy[origIdx] = nucArrArea2D[origIdx];
                        nucArrVol[origIdx] = qVoxels * pw * ph * pd;
                        if (pd <= 0) nucArrVol[origIdx] = qVoxels * pw * ph;
                        nucArrFootprint2DDetect[origIdx] = dAreaPx * pw * ph;
                        nucArrFootprint2DQuant[origIdx] = qAreaPx * pw * ph;
                        if (dAreaPx > 0) nucArrFootprint2DRatio[origIdx] = qAreaPx / dAreaPx;
                        nucArrQuantCorrectionFactor[origIdx] = Table.get("Area_Factor", qMaskRow);
                        nucArrX[origIdx]=Table.get("X",qMaskRow);nucArrY[origIdx]=Table.get("Y",qMaskRow);nucArrZ[origIdx]=Table.get("Z",qMaskRow);
                        nucArrSurf[origIdx]=Table.get("Surface_um2",qMaskRow);nucArrSphericity[origIdx]=Table.get("Sphericity",qMaskRow);
                        nucArrZSliceCount[origIdx]=Table.get("Z_Count",qMaskRow);
                        nrBoundaryQC=Table.getString("Boundary_QC",qMaskRow);
                        if(nucArrQCFlag[origIdx]=="OK")nucArrQCFlag[origIdx]=nrBoundaryQC;
                        else nucArrQCFlag[origIdx]=nucArrQCFlag[origIdx]+"|"+nrBoundaryQC;
                        if(nucArrVol[origIdx]<minVolNucUm3)nucArrQCFlag[origIdx]=nucArrQCFlag[origIdx]+"|POST_BOUNDARY_BELOW_MIN_VOLUME";

                    }
                }
                run("Close");
                
            } else {
                exit("Boundary statistics missing; stopping.");
            }
        }

        sl3dTable="NucRec3D_Nuclei"; Table.create(sl3dTable); sl3dRow=0;
        sl3dVoxelVolume=pw*ph*pd; if(sl3dVoxelVolume<=0) sl3dVoxelVolume=pw*ph;
        for(sl3dIdx=0;sl3dIdx<nucCount;sl3dIdx++) if(nucValid[sl3dIdx]) {
            sl3dID=newNucID[sl3dIdx+1];
            Table.set("Nucleus_ID",sl3dRow,sl3dID,sl3dTable);
            Table.set("Voxel_Count",sl3dRow,nucArrVol[sl3dIdx]/sl3dVoxelVolume,sl3dTable);
            Table.set("Volume_um3",sl3dRow,nucArrVol[sl3dIdx],sl3dTable);
            Table.set("Centroid_Z_px",sl3dRow,nucArrZ[sl3dIdx]-1,sl3dTable);
            Table.set("Centroid_Y_px",sl3dRow,nucArrY[sl3dIdx],sl3dTable);
            Table.set("Centroid_X_px",sl3dRow,nucArrX[sl3dIdx],sl3dTable);
            Table.set("Centroid_Z_um",sl3dRow,(nucArrZ[sl3dIdx]-1)*pd,sl3dTable);
            Table.set("Centroid_Y_um",sl3dRow,nucArrY[sl3dIdx]*ph,sl3dTable);
            Table.set("Centroid_X_um",sl3dRow,nucArrX[sl3dIdx]*pw,sl3dTable);
            Table.set("Z_Slices",sl3dRow,nucArrZSliceCount[sl3dIdx],sl3dTable);
            Table.set("Detect_Volume_um3",sl3dRow,nucArrVolDetect[sl3dIdx],sl3dTable);
            Table.set("Detect_MaxSlice_Area_um2",sl3dRow,nucArrArea2DDetect[sl3dIdx],sl3dTable);
            Table.set("Quant_MaxSlice_Area_um2",sl3dRow,nucArrArea2D[sl3dIdx],sl3dTable);
            Table.set("Quant_to_Detect_Footprint_Ratio",sl3dRow,nucArrFootprint2DRatio[sl3dIdx],sl3dTable);
            Table.set("Touches_XY_Border",sl3dRow,touchesXY[sl3dIdx],sl3dTable);
            Table.set("Touches_Z_Border",sl3dRow,(touchesTop[sl3dIdx]||touchesBottom[sl3dIdx]),sl3dTable);
            Table.set("QC",sl3dRow,nucArrQCFlag[sl3dIdx],sl3dTable); sl3dRow++;
        }
        Table.save(fileOutDir+"SL3D_Nuclei.csv",sl3dTable); selectWindow(sl3dTable); run("Close");
        
        call("java.lang.System.setProperty","sl3dv2.root",nrPackageRoot);
        call("java.lang.System.setProperty","sl3dv2.nativeLabelID",""+nucQuantMaskID);
        call("java.lang.System.setProperty","sl3dv2.output",fileOutDir);
        eval("script",File.openAsString(nrPackageRoot+"support/native_bridge.js")+"nrNativeSave(String(java.lang.System.getProperty('sl3dv2.root')),Packages.ij.WindowManager.getImage(parseInt(String(java.lang.System.getProperty('sl3dv2.nativeLabelID')))),String(java.lang.System.getProperty('sl3dv2.output')));");
        if(!File.exists(fileOutDir+"SL3D_Labels.tif")||!File.exists(fileOutDir+"SL3D_Napari_Display.json"))exit("Native TIFF export failed.");
        saveSL3DMaxOutputs(getImageIDByTitle("Nuc_Raw"),nucQuantMaskID,fileOutDir);
        File.saveString("SL3D_COMPLETE\nMacro_version=2.3.1\nNuclei="+sl3dRow+"\nPrimary_labels=SL3D_Labels.tif\nOverlay=SL3D_MaxProjection_Overlay.png\nLabel_projection=SL3D_Labels_MaxProjection.png\nNapari_labels=SL3D_Napari_Labels.tif\nNapari_scale=SL3D_Napari_Display.json\n",fileOutDir+"COMPLETE.txt");
        
        appendBatchStatus(file,"OK","NucRec3D nucleus segmentation complete",sl3dRow,0,fileOutDir);
        run("Close All");
        return;

}

// Create intermediate projection previews.
function saveSL3DMaxOutputs(rawID,labelID,outDir) {
    
    selectImage(rawID); run("Duplicate...","title=SL3D_Raw_For_Max duplicate");
    run("Z Project...","projection=[Max Intensity]"); rename("SL3D_MaxProjection");
    run("8-bit"); run("Enhance Contrast","saturated=0.35 normalize");
    saveAs("PNG",outDir+"SL3D_MaxProjection.png");
    run("RGB Color"); overlayID=getImageID();

    selectImage(labelID); run("Duplicate...","title=SL3D_Labels_For_Max duplicate");
    run("Z Project...","projection=[Max Intensity]"); rename("SL3D_Label_Max_Temp");
    run("Duplicate...","title=SL3D_Label_Color_Max duplicate");
    run("Glasbey_on_Dark"); run("RGB Color");
    saveAs("PNG",outDir+"SL3D_Labels_MaxProjection.png"); close();

    selectWindow("SL3D_Label_Max_Temp"); run("32-bit"); run("Find Edges");
    setThreshold(0.000001,1e30); run("Convert to Mask"); run("Create Selection");
    if(selectionType()!=-1) {
        selectImage(overlayID); run("Restore Selection"); setForegroundColor(0,255,255); run("Fill"); run("Select None");
    }
    selectImage(overlayID); saveAs("PNG",outDir+"SL3D_MaxProjection_Overlay.png"); close();
    if(isOpen("SL3D_Label_Max_Temp")){selectWindow("SL3D_Label_Max_Temp");close();}
    if(isOpen("SL3D_Labels_For_Max")){selectWindow("SL3D_Labels_For_Max");close();}
    if(isOpen("SL3D_Raw_For_Max")){selectWindow("SL3D_Raw_For_Max");close();}
}

function getImageIDByTitle(title) { selectWindow(title); return getImageID(); }

// Read acquisition metadata without changing the original pixel values.
function nrResolveFileBits(cziPath) {
 
 nrAcquisitionBits=0;nrAcquisitionMax=0;nrBitsEvidence="";nrBitsSelection="Unresolved";
 call("java.lang.System.setProperty","codex.nr.bits.path",cziPath);
 eval("script",nrCziBitsScript());
 nrBitsEvidence=call("java.lang.System.getProperty","codex.nr.bits.report");
 nrZoom=call("java.lang.System.getProperty","codex.nr.optics.zoom");
 nrObjectiveModel=call("java.lang.System.getProperty","codex.nr.optics.model");
 nrObjectiveMagnification=call("java.lang.System.getProperty","codex.nr.optics.mag");
 nrObjectiveNA=call("java.lang.System.getProperty","codex.nr.optics.na");
 nrOpticsEvidence=call("java.lang.System.getProperty","codex.nr.optics.report");
 if(nrBitsMode=="Manual override for all files") {
  nrAcquisitionBits=nrManualBits;
  nrBitsSelection="Manual override for all files";
 } else {
  nrAcquisitionBits=parseInt(call("java.lang.System.getProperty","codex.nr.bits.value"));
  nrBitsSelection="Auto: CZI Information/Image/ComponentBitCount";
 }
 if(isNaN(nrAcquisitionBits)) { nrAcquisitionBits=0; return; }
 if(nrAcquisitionBits<8 || nrAcquisitionBits>16 || nrAcquisitionBits!=floor(nrAcquisitionBits)) {
  nrAcquisitionBits=0; return;
 }
 nrAcquisitionMax=pow(2,nrAcquisitionBits)-1;
}
function nrCziBitsScript() {
 s="";
 s += "// Only explicit CZI Image/ComponentBitCount is accepted, never storage depth alone.\n";
 s += "function nrFirstMeta(entries,patterns) {\n";
 s += " for(var p=0;p<patterns.length;p++) for(var i=0;i<entries.length;i++) {\n";
 s += "  var key=String(entries[i][0]), value=String(entries[i][1]).replace(/^\\s+|\\s+$/g,'');\n";
 s += "  if(patterns[p].test(key) && value.length) return value;\n";
 s += " }\n";
 s += " return '';\n";
 s += "}\n";
 s += "function nrResolveCziBits(entries, storageBits) {\n";
 s += " var found=[], evidence=[], invalid=false;\n";
 s += " for(var i=0;i<entries.length;i++) {\n";
 s += "  var key=String(entries[i][0]), value=String(entries[i][1]).replace(/^\\s+|\\s+$/g,'');\n";
 s += "  if(!/(^|\\|)Information\\|Image\\|ComponentBitCount(?: #\\d+)?$/.test(key)) continue;\n";
 s += "  evidence.push(key+'='+value);\n";
 s += "  var b=Number(value);\n";
 s += "  if(!/^\\d+$/.test(value) || b<8 || b>16 || Math.floor(b)!==b) invalid=true;\n";
 s += "  else if(found.indexOf(b)<0) found.push(b);\n";
 s += " }\n";
 s += " var reason='';\n";
 s += " if(!evidence.length) reason='Explicit CZI ComponentBitCount is missing; storage bits are not acquisition bits.';\n";
 s += " else if(invalid) reason='ComponentBitCount is invalid or outside the supported 8-16 range.';\n";
 s += " else if(found.length!==1) reason='Conflicting ComponentBitCount values; no single bit depth can be selected.';\n";
 s += " else if(!storageBits.length) reason='Unsigned integer storage type could not be verified.';\n";
 s += " else for(var i=0;i<storageBits.length;i++) if(found[0]>storageBits[i]) reason='ComponentBitCount exceeds the stored pixel depth.';\n";
 s += " return {bits:reason?0:found[0], report:(reason||'Auto: explicit CZI ComponentBitCount verified.')+'\\n'+evidence.join('\\n')+'\\nStorage bits (validation only): '+storageBits.join(',')};\n";
 s += "}\n";
 s += "var Sys=java.lang.System, reader=null;\n";
 s += "Sys.setProperty('codex.nr.bits.value','0');\n";
 s += "Sys.setProperty('codex.nr.bits.report','Metadata read did not complete.');\n";
 s += "Sys.setProperty('codex.nr.optics.zoom','unknown'); Sys.setProperty('codex.nr.optics.model','unknown');\n";
 s += "Sys.setProperty('codex.nr.optics.mag','unknown'); Sys.setProperty('codex.nr.optics.na','unknown');\n";
 s += "Sys.setProperty('codex.nr.optics.report','Optics metadata read did not complete.');\n";
 s += "try {\n";
 s += " reader=new Packages.loci.formats.in.ZeissCZIReader();\n";
 s += " var opts=new Packages.loci.formats.in.DynamicMetadataOptions();\n";
 s += " opts.setBoolean('zeissczi.attachments',false);\n";
 s += " reader.setMetadataOptions(opts);\n";
 s += " reader.setOriginalMetadataPopulated(true);\n";
 s += " reader.setId(String(Sys.getProperty('codex.nr.bits.path')));\n";
 s += " var meta=reader.getGlobalMetadata(), keys=meta.keySet().iterator(), entries=[];\n";
 s += " while(keys.hasNext()) {\n";
 s += "  var k=keys.next(), v=meta.get(k);\n";
 s += "  if(v instanceof java.util.List) {\n";
 s += "   for(var j=0;j<v.size();j++) entries.push([String(k),String(v.get(j))]);\n";
 s += "  } else entries.push([String(k),String(v)]);\n";
 s += " }\n";
 s += " var zoom=nrFirstMeta(entries,[/(^|\\|)Experiment\\|AcquisitionBlock\\|AcquisitionModeSetup\\|RtZoom$/,/(^|\\|)Experiment\\|AcquisitionBlock\\|AcquisitionModeSetup\\|ZoomX$/,/(^|\\|)Information\\|Image\\|Channel\\|LaserScanInfo\\|ZoomX(?: #\\d+)?$/]);\n";
 s += " var model=nrFirstMeta(entries,[/(^|\\|)Information\\|Instrument\\|Objective\\|Manufacturer\\|Model$/,/(^|\\|)Experiment\\|AcquisitionBlock\\|AcquisitionModeSetup\\|Objective$/]);\n";
 s += " var mag=nrFirstMeta(entries,[/(^|\\|)Information\\|Instrument\\|Objective\\|NominalMagnification$/]);\n";
 s += " var na=nrFirstMeta(entries,[/(^|\\|)Information\\|Instrument\\|Objective\\|LensNA$/]);\n";
 s += " if(!zoom)zoom='unknown'; if(!model)model='unknown'; if(!mag)mag='unknown'; if(!na)na='unknown';\n";
 s += " Sys.setProperty('codex.nr.optics.zoom',zoom); Sys.setProperty('codex.nr.optics.model',model); Sys.setProperty('codex.nr.optics.mag',mag); Sys.setProperty('codex.nr.optics.na',na);\n";
 s += " Sys.setProperty('codex.nr.optics.report','Auto CZI optics metadata:\\nObjective='+model+'\\nNominalMagnification='+mag+'\\nLensNA='+na+'\\nDigitalZoom='+zoom+'\\nSpatial scaling uses imported calibrated voxel dimensions, not zoom alone.');\n";
 s += " var depths=[], supported=true, types=[];\n";
 s += " for(var i=0;i<reader.getSeriesCount();i++) {\n";
 s += "  reader.setSeries(i);\n";
 s += "  var pt=reader.getPixelType(), FT=Packages.loci.formats.FormatTools;\n";
 s += "  types.push(String(FT.getPixelTypeString(pt)));\n";
 s += "  if(reader.isRGB() || (pt!==FT.UINT8 && pt!==FT.UINT16)) supported=false;\n";
 s += "  depths.push(Number(FT.getBytesPerPixel(pt))*8);\n";
 s += " }\n";
 s += " var result=nrResolveCziBits(entries,supported?depths:[]);\n";
 s += " Sys.setProperty('codex.nr.bits.value',String(result.bits));\n";
 s += " Sys.setProperty('codex.nr.bits.report',result.report+'\\nPixel types: '+types.join(','));\n";
 s += "} catch(e) {\n";
 s += " Sys.setProperty('codex.nr.bits.value','0');\n";
 s += " Sys.setProperty('codex.nr.bits.report','Unable to read CZI acquisition bit metadata: '+String(e));\n";
 s += "} finally {\n";
 s += " if(reader!==null) { try { reader.close(); } catch(ignore) {} }\n";
 s += "}\n";
 return s;
}
function nrCheckCalibration(px,py,pz,u,frames,slices) {
 nrCalibrationWarning="";
 if(frames!=1 || slices<2) return "Requires a single-timepoint 3D stack.";
 if(!(px>0 && py>0 && pz>0)) return "Invalid voxel size.";
 if(!(u=="um" || u=="µm" || u=="micron" || u=="microns" || u=="micrometer" || u=="micrometers")) return "Voxel units must be micrometers.";
 if(abs(px-py)/px>0.01) return "Square XY pixels are required (within 1%).";
 return "";
}
function nrResizeXY(w,h,interpolation) {
 if(getWidth()!=w || getHeight()!=h) run("Size...","width="+w+" height="+h+" depth=1 interpolation="+interpolation);
}

function nrEmbeddedLink() {
 s="";
 s += "/* NR_LINK_V0_6: bounded fork/join repair and candidate linkage, explicit review flags. ES5 for Fiji. */\n";
 s += "function nrLink(data,opt) {\n";
 s += " var w=data.w,h=data.h,nz=data.nz,wh=w*h,L=data.low,H=data.high;\n";
 s += " var sx=data.sx,sy=data.sy,offset=[0],maxima=[],nodes=[null],z,i,p,id,n;\n";
 s += " for(z=0;z<nz;z++) {var mx=0;for(p=z*wh;p<(z+1)*wh;p++)if(L[p]>mx)mx=L[p];maxima[z]=mx;offset[z+1]=offset[z]+mx;}\n";
 s += " n=offset[nz];var parent=[],flags=[],adj=[],bestPrev=[],bestNext=[],edges=[],pairByZ=[];\n";
 s += " for(i=0;i<=n;i++){parent[i]=i;flags[i]=[];adj[i]=[];bestPrev[i]=null;bestNext[i]=null;}\n";
 s += " for(z=0;z<nz;z++)for(i=1;i<=maxima[z];i++)nodes[offset[z]+i]={z:z,local:i,area:0,high:0,x:0,y:0,strong:false};\n";
 s += " for(z=0;z<nz;z++)for(p=0;p<wh;p++){id=L[z*wh+p];if(!id)continue;var a=nodes[offset[z]+id];a.area++;a.x+=p%w;a.y+=Math.floor(p/w);if(H[z*wh+p]>0)a.high++;}\n";
 s += " function root(i){while(parent[i]!=i){parent[i]=parent[parent[i]];i=parent[i];}return i;}\n";
 s += " function unite(a,b){a=root(a);b=root(b);if(a!=b)parent[b]=a;}\n";
 s += " function valid(i){return nodes[i]&&nodes[i].area*sx*sy>=opt.minSliceArea;}\n";
 s += " for(i=1;i<=n;i++){var a=nodes[i];if(a.area){a.x/=a.area;a.y/=a.area;a.strong=a.high/a.area>=opt.strongFraction;}}\n";
 s += " // Exact adjacent-slice intersections. No rectangle-based overlap.\n";
 s += " for(z=0;z<nz-1;z++){\n";
 s += "  var counts={};\n";
 s += "  for(p=0;p<wh;p++){var la=L[z*wh+p],lb=L[(z+1)*wh+p];if(!la||!lb)continue;var aa=offset[z]+la,bb=offset[z+1]+lb;if(!valid(aa)||!valid(bb))continue;var key=aa+','+bb;counts[key]=(counts[key]||0)+1;}\n";
 s += "  for(var key in counts){var ab=key.split(','),aa=+ab[0],bb=+ab[1],a=nodes[aa],b=nodes[bb],inter=counts[key],dx=(a.x-b.x)*sx,dy=(a.y-b.y)*sy;\n";
 s += "   var e={a:aa,b:bb,intersection:inter,iou:inter/(a.area+b.area-inter),smallCoverage:inter/Math.min(a.area,b.area),shift:Math.sqrt(dx*dx+dy*dy),accepted:false};\n";
 s += "   edges.push(e);adj[aa].push(e);adj[bb].push(e);\n";
 s += "   if(e.shift<=opt.maxShift){if(!bestNext[aa]||e.iou>bestNext[aa].iou)bestNext[aa]=e;if(!bestPrev[bb]||e.iou>bestPrev[bb].iou)bestPrev[bb]=e;}\n";
 s += "  }\n";
 s += " }\n";
 s += " for(i=0;i<edges.length;i++){var e=edges[i];if(bestNext[e.a]===e&&bestPrev[e.b]===e&&e.iou>=opt.minIoU&&e.smallCoverage>=opt.minCoverage){unite(e.a,e.b);e.accepted=true;}}\n";
 s += " // Repair a one-slice fragment only with support on both flanking slices,\n";
 s += " // where those flanks already belong to the SAME reciprocal-overlap chain.\n";
 s += " var sliceMembers={};\n";
 s += " for(i=1;i<=n;i++)if(valid(i)){var r=root(i);if(!sliceMembers[r])sliceMembers[r]=[];sliceMembers[r].push(i);}\n";
 s += " var repairs=[];\n";
 s += " for(i=1;i<=n;i++)if(valid(i)&&sliceMembers[root(i)].length===1){\n";
 s += "  var a=nodes[i],possible={},candidates=[];\n";
 s += "  if(a.strong||a.z===0||a.z===nz-1)continue;\n";
 s += "  for(var j=0;j<adj[i].length;j++){var e=adj[i][j],other=e.a===i?e.b:e.a,b=nodes[other];if(e.shift>opt.maxShift||e.intersection/a.area<opt.fragmentCoverage)continue;var r=root(other);if(r===root(i))continue;if(!possible[r])possible[r]={prev:[],next:[]};possible[r][b.z<a.z?'prev':'next'].push(other);}\n";
 s += "  for(var rr in possible){var v=possible[rr];if(!v.prev.length||!v.next.length)continue;var members=sliceMembers[rr],same=[];for(var j=0;j<members.length;j++)if(nodes[members[j]].z===a.z)same.push(members[j]);\n";
 s += "   if(same.length===1&&a.area<=nodes[same[0]].area*opt.maxFragmentRatio)candidates.push({fragment:i,main:same[0],root:+rr});\n";
 s += "  }\n";
 s += "  if(candidates.length===1)repairs.push(candidates[0]);\n";
 s += " }\n";
 s += " // Require touching (8-neighbour) regions in this slice, avoiding remote unions.\n";
 s += " for(i=0;i<repairs.length;i++){var rp=repairs[i],a=nodes[rp.fragment],touch=false,z=a.z;\n";
 s += "  for(p=0;p<wh&&!touch;p++)if(L[z*wh+p]===a.local){var x=p%w,y=Math.floor(p/w);for(var dy=-1;dy<=1;dy++)for(var dx=-1;dx<=1;dx++){var xx=x+dx,yy=y+dy;if(xx>=0&&xx<w&&yy>=0&&yy<h&&L[z*wh+yy*w+xx]===nodes[rp.main].local)touch=true;}}\n";
 s += "  if(touch){unite(rp.main,rp.fragment);flags[rp.main].push('SLICE_UNION_REVIEW');rp.accepted=true;}else rp.accepted=false;\n";
 s += " }\n";
 s += " // Bounded fork/join repair, using pre-existing chains and exact mask evidence.\n";
 s += " // No GT, intensity thresholds, or changes to reciprocal linkage are used here.\n";
 s += " var chainGroups={},chainPairs={},chainRepairs=[],intersections={};\n";
 s += " for(i=1;i<=n;i++)if(valid(i)){\n";
 s += "  var rr=root(i),a=nodes[i];if(!chainGroups[rr])chainGroups[rr]={root:rr,members:[],byZ:{},strongZ:{},minZ:nz,maxZ:-1};\n";
 s += "  var cg=chainGroups[rr];cg.members.push(i);if(!cg.byZ[a.z])cg.byZ[a.z]=[];cg.byZ[a.z].push(i);\n";
 s += "  if(a.strong)cg.strongZ[a.z]=true;cg.minZ=Math.min(cg.minZ,a.z);cg.maxZ=Math.max(cg.maxZ,a.z);\n";
 s += " }\n";
 s += " for(i=0;i<edges.length;i++){\n";
 s += "  var e=edges[i];intersections[e.a+','+e.b]=e.intersection;\n";
 s += "  var ra=root(e.a),rb=root(e.b);if(ra===rb)continue;\n";
 s += "  var key=Math.min(ra,rb)+','+Math.max(ra,rb);chainPairs[key]=[ra,rb];\n";
 s += " }\n";
 s += " function intersection(aa,bb){if(nodes[aa].z>nodes[bb].z){var tmp=aa;aa=bb;bb=tmp;}return intersections[aa+','+bb]||0;}\n";
 s += " function envelope(mother,kids){\n";
 s += "  var a=nodes[mother],b=nodes[kids[0]],c=nodes[kids[1]],area=b.area+c.area;\n";
 s += "  var inter=intersection(mother,kids[0])+intersection(mother,kids[1]);\n";
 s += "  var cx=(b.x*b.area+c.x*c.area)/area,cy=(b.y*b.area+c.y*c.area)/area;\n";
 s += "  var dx=(a.x-cx)*sx,dy=(a.y-cy)*sy;\n";
 s += "  return {mother:mother,kids:kids,iou:inter/(a.area+area-inter),smallCoverage:inter/Math.min(a.area,area),areaRatio:Math.max(a.area,area)/Math.min(a.area,area),shift:Math.sqrt(dx*dx+dy*dy)};\n";
 s += " }\n";
 s += " function envelopeOK(e){return e.iou>=.45&&e.smallCoverage>=.70&&e.areaRatio<=2&&e.shift<=3;}\n";
 s += " var contactOffsets=[];\n";
 s += " for(var dy=-Math.ceil(.60/sy);dy<=Math.ceil(.60/sy);dy++)for(var dx=-Math.ceil(.60/sx);dx<=Math.ceil(.60/sx);dx++){\n";
 s += "  var dd=dx*dx*sx*sx+dy*dy*sy*sy;if(dd>0&&dd<=.60*.60+1e-12)contactOffsets.push({dx:dx,dy:dy,d:dd});\n";
 s += " }\n";
 s += " contactOffsets.sort(function(a,b){return a.d-b.d;});\n";
 s += " function nearby(aa,bb){\n";
 s += "  var a=nodes[aa],b=nodes[bb];if(a.area>b.area){var t=a;a=b;b=t;}\n";
 s += "  var base=a.z*wh;\n";
 s += "  for(var p=0;p<wh;p++)if(L[base+p]===a.local){\n";
 s += "   var x=p%w,y=Math.floor(p/w);\n";
 s += "   if(x>0&&x<w-1&&y>0&&y<h-1&&L[base+p-1]===a.local&&L[base+p+1]===a.local&&L[base+p-w]===a.local&&L[base+p+w]===a.local)continue;\n";
 s += "   for(var k=0;k<contactOffsets.length;k++){var o=contactOffsets[k],xx=x+o.dx,yy=y+o.dy;if(xx>=0&&xx<w&&yy>=0&&yy<h&&L[base+yy*w+xx]===b.local)return true;}\n";
 s += "  }\n";
 s += "  return false;\n";
 s += " }\n";
 s += " if(!(data.sz>0))throw new Error('Fork/join repair requires calibrated positive Z spacing');\n";
 s += " for(var key in chainPairs){\n";
 s += "  var pair=chainPairs[key],ga=chainGroups[pair[0]],gb=chainGroups[pair[1]];\n";
 s += "  if(ga.minZ>gb.minZ){var t=ga;ga=gb;gb=t;}\n";
 s += "  var first=gb.minZ,last=ga.maxZ,span=last-first+1;\n";
 s += "  if(!(ga.minZ<gb.minZ&&ga.maxZ<gb.maxZ&&span>=1&&span<=4&&span*data.sz<=1.2+1e-9&&first>0&&last<nz-1))continue;\n";
 s += "  if(Object.keys(ga.strongZ).length<2||Object.keys(gb.strongZ).length<2)continue;\n";
 s += "  var ma=ga.byZ[first-1],mb=gb.byZ[last+1];if(!ma||!mb||ma.length!==1||mb.length!==1)continue;\n";
 s += "  var simple=true;\n";
 s += "  for(z=first;z<=last;z++)if(!ga.byZ[z]||!gb.byZ[z]||ga.byZ[z].length!==1||gb.byZ[z].length!==1)simple=false;\n";
 s += "  if(!simple)continue;\n";
 s += "  var before=envelope(ma[0],[ga.byZ[first][0],gb.byZ[first][0]]),after=envelope(mb[0],[ga.byZ[last][0],gb.byZ[last][0]]);\n";
 s += "  var rp={a:ga.root,b:gb.root,firstZ:first,lastZ:last,spanUm:span*data.sz,before:before,after:after,accepted:false,reason:''};\n";
 s += "  chainRepairs.push(rp);\n";
 s += "  if(!envelopeOK(before)||!envelopeOK(after)){rp.reason='ENVELOPE_DISCONTINUITY';continue;}\n";
 s += "  var close=true;for(z=first;z<=last&&close;z++)close=nearby(ga.byZ[z][0],gb.byZ[z][0]);\n";
 s += "  if(!close){rp.reason='SEPARATED_CROSS_SECTIONS';continue;}\n";
 s += "  rp.reason='SUPPORTED_FORK_JOIN';\n";
 s += " }\n";
 s += " // Accept only mutually unambiguous pairs, in one pass; no cascading unions.\n";
 s += " var degree={};for(i=0;i<chainRepairs.length;i++){var rp=chainRepairs[i];if(rp.reason!=='SUPPORTED_FORK_JOIN')continue;degree[rp.a]=(degree[rp.a]||0)+1;degree[rp.b]=(degree[rp.b]||0)+1;}\n";
 s += " for(i=0;i<chainRepairs.length;i++){\n";
 s += "  var rp=chainRepairs[i];if(rp.reason!=='SUPPORTED_FORK_JOIN')continue;\n";
 s += "  if(degree[rp.a]!==1||degree[rp.b]!==1){rp.reason='AMBIGUOUS_CHAIN_PARTNERS';continue;}\n";
 s += "  unite(rp.a,rp.b);flags[rp.a].push('MULTISLICE_REJOIN_REVIEW');flags[rp.b].push('MULTISLICE_REJOIN_REVIEW');rp.accepted=true;\n";
 s += " }\n";
 s += " var groups={};\n";
 s += " for(i=1;i<=n;i++)if(valid(i)){var r=root(i);if(!groups[r])groups[r]={members:[],strongCount:0,flags:[]};groups[r].members.push(i);if(nodes[i].strong)groups[r].strongCount++;for(var j=0;j<flags[i].length;j++)groups[r].flags.push(flags[i][j]);}\n";
 s += " var mapping=[],groupList=[],gid=0;for(i=0;i<=n;i++)mapping[i]=0;\n";
 s += " for(var r in groups){var g=groups[r];if(!g.strongCount)continue;gid++;g.id=gid;var hasWeak=false,highZ={},zSeen={};\n";
 s += "  for(var j=0;j<g.members.length;j++){var k=g.members[j],a=nodes[k];mapping[k]=gid;zSeen[a.z]=true;if(a.strong)highZ[a.z]=true;else hasWeak=true;}\n";
 s += "  var blocks=0;for(z=0;z<nz;z++)if(highZ[z]&&!highZ[z-1])blocks++;\n";
 s += "  if(hasWeak)g.flags.push('LOW_THRESHOLD_RESCUE');if(blocks>1)g.flags.push('MULTIPLE_HIGH_Z_SEGMENTS_REVIEW');\n";
 s += "  g.flags=g.flags.filter(function(v,k,ar){return ar.indexOf(v)===k;});groupList.push(g);\n";
 s += " }\n";
 s += " return {mapping:mapping,nLabels:gid,offset:offset,maxima:maxima,nodes:nodes,edges:edges,repairs:repairs,chainRepairs:chainRepairs,groups:groupList};\n";
 s += "}\n";
 s += "if(typeof module!='undefined'&&module.exports)module.exports={nrLink:nrLink};\n";
 s += "else if(typeof NR_LINK_CFG!='undefined') (function(){\n";
 s += " var WM=Packages.ij.WindowManager,RT=Packages.ij.measure.ResultsTable;\n";
 s += " var lo=WM.getImage(NR_LINK_CFG.low),hi=WM.getImage(NR_LINK_CFG.high);\n";
 s += " var w=lo.getWidth(),h=lo.getHeight(),nz=lo.getStackSize(),wh=w*h;\n";
 s += " if(hi.getWidth()!=w||hi.getHeight()!=h||hi.getStackSize()!=nz)throw new Error('High/low dimensions mismatch');\n";
 s += " var L=java.lang.reflect.Array.newInstance(java.lang.Integer.TYPE,wh*nz),H=java.lang.reflect.Array.newInstance(java.lang.Integer.TYPE,wh*nz);\n";
 s += " for(var z=0;z<nz;z++){var lp=lo.getStack().getProcessor(z+1),hp=hi.getStack().getProcessor(z+1);for(var p=0;p<wh;p++){L[z*wh+p]=lp.getf(p)|0;H[z*wh+p]=hp.getf(p)|0;}}\n";
 s += " var r=nrLink({w:w,h:h,nz:nz,low:L,high:H,sx:NR_LINK_CFG.sx,sy:NR_LINK_CFG.sy,sz:NR_LINK_CFG.sz},{minSliceArea:3,strongFraction:.5,minIoU:.25,minCoverage:.5,maxShift:5,fragmentCoverage:.3,maxFragmentRatio:.6});\n";
 s += " var rt=new RT();var groupFlags={};for(var j=0;j<r.groups.length;j++)groupFlags[r.groups[j].id]=r.groups[j].flags.join('|');\n";
 s += " for(var i=1;i<r.mapping.length;i++){rt.incrementCounter();rt.addValue('Raw_ID',i);rt.addValue('Linked_ID',r.mapping[i]);rt.addValue('QC',groupFlags[r.mapping[i]]||'');}\n";
 s += " java.lang.System.setProperty('codex.nr.link.review',JSON.stringify({engine:'NR_LINK_V0_6',chainRepairs:r.chainRepairs}));\n";
 s += " rt.show('NR_Link_Mapping');\n";
 s += " var folder=String(java.lang.System.getProperty('codex.nr.linkout'));\n";
 s += "})();\n";
 return s;
}

function nrEmbeddedQuant() {
 s="";
 s += "/* NR_QUANT_V0_5: same tested v0.2 core, single-alpha adapter. */\n";
 s += "/* NR Boundary Engine v0.2. Experimental, shrink-only, ID-preserving.\n";
 s += " * Pure core below is also tested in Node. Fiji adapter uses the same core.\n";
 s += " * Six-face physical geodesic clearance is for seeds, not Euclidean morphology.\n";
 s += " */\n";
 s += "function nrRun(data, opt, alloc, progress) {\n";
 s += "    var w=data.w,h=data.h,nz=data.nz,N=w*h*nz,wh=w*h,L=data.labels,I=data.smooth;\n";
 s += "    var sx=data.sx,sy=data.sy,sz=data.sz,n=data.nLabels;\n";
 s += "    var xyDist=alloc('float',N);\n";
 s += "    var dist=alloc('float',N),seen=alloc('int',N),eligible=alloc('byte',N);\n";
 s += "    var vox=[],bg=[],core=[],stats=[],best=[],maxd=[];\n";
 s += "    var id,p,x,y,z,j,q,k;\n";
 s += "    for(id=0;id<=n;id++){vox[id]=[];bg[id]=[];core[id]=[];stats[id]={};best[id]=-1;maxd[id]=0;}\n";
 s += "    function neighbors(p,fn){\n";
 s += "        var z=Math.floor(p/wh),r=p-z*wh,y=Math.floor(r/w),x=r-y*w;\n";
 s += "        fn(x>0?p-1:-1,sx);fn(x<w-1?p+1:-1,sx);\n";
 s += "        fn(y>0?p-w:-1,sy);fn(y<h-1?p+w:-1,sy);\n";
 s += "        fn(z>0?p-wh:-1,sz);fn(z<nz-1?p+wh:-1,sz);\n";
 s += "    }\n";
 s += "    var hp=[],hd=[];\n";
 s += "    function push(p,d){var i=hp.length;hp.push(p);hd.push(d);while(i>0){var a=(i-1)>>1;if(hd[a]<=d)break;hp[i]=hp[a];hd[i]=hd[a];i=a;}hp[i]=p;hd[i]=d;}\n";
 s += "    function pop(){var ans=[hp[0],hd[0]],p=hp.pop(),d=hd.pop(),len=hp.length;if(len){var i=0;while(2*i+1<len){var c=2*i+1;if(c+1<len&&hd[c+1]<hd[c])c++;if(hd[c]>=d)break;hp[i]=hp[c];hd[i]=hd[c];i=c;}hp[i]=p;hd[i]=d;}return ans;}\n";
 s += "    for(p=0;p<N;p++){\n";
 s += "        id=L[p];if(!id)continue;vox[id].push(p);dist[p]=1e20;\n";
 s += "        var dd=1e20;neighbors(p,function(q,step){if(q<0||L[q]!=id)dd=Math.min(dd,step/2);});\n";
 s += "        if(dd<1e19){dist[p]=dd;push(p,dd);}\n";
 s += "    }\n";
 s += "    while(hp.length){var top=pop();p=top[0];var dv=top[1];if(dv>dist[p]+1e-6)continue;id=L[p];neighbors(p,function(q,step){if(q>=0&&L[q]==id&&dv+step<dist[q]-1e-6){dist[q]=dv+step;push(q,dv+step);}});}\n";
 s += "    // XY-only physical clearance: short Z extent must not flatten centrality.\n";
 s += "    for(p=0;p<N;p++){\n";
 s += "        id=L[p];if(!id)continue;xyDist[p]=1e20;\n";
 s += "        z=Math.floor(p/wh);var rr=p-z*wh;y=Math.floor(rr/w);x=rr-y*w;\n";
 s += "        var dd=1e20;\n";
 s += "        if(x==0||x==w-1||L[p-1]!=id||L[p+1]!=id)dd=Math.min(dd,sx/2);\n";
 s += "        if(y==0||y==h-1||L[p-w]!=id||L[p+w]!=id)dd=Math.min(dd,sy/2);\n";
 s += "        if(dd<1e19){xyDist[p]=dd;push(p,dd);}\n";
 s += "    }\n";
 s += "    while(hp.length){var tt=pop();p=tt[0];var dv=tt[1];if(dv>xyDist[p]+1e-6)continue;id=L[p];\n";
 s += "        z=Math.floor(p/wh);var rr=p-z*wh;y=Math.floor(rr/w);x=rr-y*w;\n";
 s += "        var qs=[x>0?p-1:-1,x<w-1?p+1:-1,y>0?p-w:-1,y<h-1?p+w:-1];\n";
 s += "        for(k=0;k<4;k++){q=qs[k];var st=k<2?sx:sy;if(q>=0&&L[q]==id&&dv+st<xyDist[q]-1e-6){xyDist[q]=dv+st;push(q,dv+st);}}\n";
 s += "    }\n";
 s += "    function quantile(a,f){a.sort(function(a,b){return a-b;});return a.length?a[Math.floor((a.length-1)*f)]:NaN;}\n";
 s += "    var rx=Math.max(1,Math.round(opt.bgDistance/sx)),ry=Math.max(1,Math.round(opt.bgDistance/sy)),rz=Math.max(1,Math.round(opt.bgDistance/sz));\n";
 s += "    for(id=1;id<=n;id++){\n";
 s += "        var v=vox[id];if(!v.length)continue;\n";
 s += "        for(j=0;j<v.length;j++){p=v[j];if(xyDist[p]>maxd[id])maxd[id]=xyDist[p];}\n";
 s += "        var coreCut=Math.min(opt.coreDistance,0.5*maxd[id]);\n";
 s += "        for(j=0;j<v.length;j++){\n";
 s += "            p=v[j];if(xyDist[p]>=coreCut)core[id].push(I[p]);\n";
 s += "            var boundary=false;neighbors(p,function(q,st){if(q<0||L[q]!=id)boundary=true;});if(!boundary)continue;\n";
 s += "            z=Math.floor(p/wh);var rem=p-z*wh;y=Math.floor(rem/w);x=rem-y*w;\n";
 s += "            var points=[[x-rx,y,z],[x+rx,y,z],[x,y-ry,z],[x,y+ry,z]];\n";
 s += "            for(k=0;k<4;k++){var pt=points[k];if(pt[0]<0||pt[0]>=w||pt[1]<0||pt[1]>=h||pt[2]<0||pt[2]>=nz)continue;q=pt[2]*wh+pt[1]*w+pt[0];if(L[q]==0&&seen[q]!=id){seen[q]=id;bg[id].push(I[q]);}}\n";
 s += "        }\n";
 s += "        stats[id]={background:quantile(bg[id],0.5),backgroundUpper:quantile(bg[id],0.75),reference:quantile(core[id],0.5),backgroundSamples:bg[id].length,coreSamples:core[id].length};\n";
 s += "    }\n";
 s += "    var outputs=[];\n";
 s += "    for(var ai=0;ai<opt.alphas.length;ai++){\n";
 s += "        var alpha=opt.alphas[ai],out=alloc('int',N),flags=[],queue=alloc('int',N);\n";
 s += "        for(id=1;id<=n;id++){\n";
 s += "            if(progress)progress('Boundary alpha '+alpha+': nucleus '+id+'/'+n,id/n);\n";
 s += "            var v=vox[id],s=stats[id];flags[id]='';if(!v.length){flags[id]='ABSENT_ID';continue;}\n";
 s += "            if(s.backgroundSamples<opt.minBackground||!(s.reference>s.backgroundUpper)){\n";
 s += "                for(j=0;j<v.length;j++)out[v[j]]=id;\n";
 s += "                flags[id]='UNRESOLVED_BACKGROUND_RETAIN_DETECT';continue;\n";
 s += "            }\n";
 s += "            var th=s.background+alpha*(s.reference-s.background);\n";
 s += "            // Limit intensity-driven removal to an outer XY band. Dim nuclear\n";
 s += "            // interiors stay eligible even when connected to an external gap.\n";
 s += "            var band=(opt.boundaryBand===undefined)?0.50:opt.boundaryBand;\n";
 s += "            for(j=0;j<v.length;j++){p=v[j];eligible[p]=(I[p]>=th||xyDist[p]>=band)?1:0;}\n";
 s += "            var components=[],bestComponent=[],bestScore=-1;\n";
 s += "            for(j=0;j<v.length;j++){\n";
 s += "                var seed=v[j];if(!eligible[seed])continue;\n";
 s += "                var head=0,tail=0;queue[tail++]=seed;eligible[seed]=0;var component=[],score=0;\n";
 s += "                while(head<tail){p=queue[head++];component.push(p);score+=Math.min(xyDist[p],band);\n";
 s += "                    z=Math.floor(p/wh);var rem=p-z*wh;y=Math.floor(rem/w);x=rem-y*w;\n";
 s += "                    for(var dz=-1;dz<=1;dz++)for(var dy=-1;dy<=1;dy++)for(var dx=-1;dx<=1;dx++){\n";
 s += "                        if(dx==0&&dy==0&&dz==0)continue;var xx=x+dx,yy=y+dy,zz=z+dz;\n";
 s += "                        if(xx<0||xx>=w||yy<0||yy>=h||zz<0||zz>=nz)continue;q=zz*wh+yy*w+xx;\n";
 s += "                        if(L[q]==id&&eligible[q]){eligible[q]=0;queue[tail++]=q;}\n";
 s += "                    }\n";
 s += "                }\n";
 s += "                if(score>bestScore){bestScore=score;bestComponent=component;}\n";
 s += "            }\n";
 s += "            if(!bestComponent.length){for(j=0;j<v.length;j++)out[v[j]]=id;flags[id]='NO_COMPONENT_RETAIN_DETECT';continue;}\n";
 s += "            for(j=0;j<bestComponent.length;j++)out[bestComponent[j]]=id;\n";
 s += "            var head=0,tail=0;\n";
 s += "            // Fill only 3D enclosed cavities inside this original label.\n";
 s += "            head=0;tail=0;\n";
 s += "            for(j=0;j<v.length;j++){p=v[j];eligible[p]=0;if(out[p])continue;var edge=false;neighbors(p,function(q,st){if(q<0||L[q]!=id)edge=true;});if(edge){eligible[p]=1;queue[tail++]=p;}}\n";
 s += "            while(head<tail){p=queue[head++];neighbors(p,function(q,st){if(q>=0&&L[q]==id&&!out[q]&&!eligible[q]){eligible[q]=1;queue[tail++]=q;}});}\n";
 s += "            var kept=0;for(j=0;j<v.length;j++){p=v[j];if(!out[p]&&!eligible[p])out[p]=id;if(out[p])kept++;}\n";
 s += "            var fraction=kept/v.length;\n";
 s += "            if(fraction<0.70){for(j=0;j<v.length;j++)out[v[j]]=id;flags[id]='REJECT_LARGE_CHANGE_RETAIN_DETECT';}\n";
 s += "            if(fraction>0.99)flags[id]='REVIEW_AT_DETECTION_LIMIT';\n";
 s += "            if(!flags[id])flags[id]='REVIEW_REQUIRED';\n";
 s += "        }\n";
 s += "        outputs.push({alpha:alpha,labels:out,flags:flags});\n";
 s += "    }\n";
 s += "    return {outputs:outputs,stats:stats};\n";
 s += "}\n";
 s += "(function(){\n";
 s += " var IJ=Packages.ij.IJ,WM=Packages.ij.WindowManager,RT=Packages.ij.measure.ResultsTable;\n";
 s += " function alloc(t,n){return java.lang.reflect.Array.newInstance(t==='float'?java.lang.Float.TYPE:t==='byte'?java.lang.Byte.TYPE:java.lang.Integer.TYPE,n);}\n";
 s += " var raw=WM.getImage(NR_Q_CFG.raw),det=WM.getImage(NR_Q_CFG.detect),cal=raw.getCalibration();\n";
 s += " var w=raw.getWidth(),h=raw.getHeight(),nz=raw.getStackSize(),wh=w*h,N=wh*nz,n=NR_Q_CFG.n;\n";
 s += " if(det.getWidth()!=w||det.getHeight()!=h||det.getStackSize()!=nz)throw new Error('Quant dimensions mismatch');\n";
 s += " if(n>65535)throw new Error('Label count exceeds 16-bit range');\n";
 s += " var sm=raw.duplicate();IJ.run(sm,'32-bit','');Packages.ij.plugin.GaussianBlur3D.blur(sm,.20/cal.pixelWidth,.20/cal.pixelHeight,.20/cal.pixelDepth);\n";
 s += " var L=alloc('int',N),I=alloc('float',N);\n";
 s += " for(var z=0;z<nz;z++){var lp=det.getStack().getProcessor(z+1),ip=sm.getStack().getProcessor(z+1);for(var p=0;p<wh;p++){L[z*wh+p]=lp.getf(p)|0;I[z*wh+p]=ip.getf(p);}}\n";
 s += " var result=nrRun({w:w,h:h,nz:nz,sx:cal.pixelWidth,sy:cal.pixelHeight,sz:cal.pixelDepth,nLabels:n,labels:L,smooth:I},{alphas:[.25],coreDistance:.35,bgDistance:.8,minBackground:30},alloc,function(s,v){IJ.showStatus(s);IJ.showProgress(v);});\n";
 s += " sm.close();var A=result.outputs[0].labels,F=result.outputs[0].flags;\n";
 s += "// Existing boundary output is the only input changed by the local terminal step.\n";
 s += "var temporary=IJ.createImage('SL3D_Terminal_Work','16-bit black',w,h,nz);\n";
 s += "temporary.setCalibration(cal.copy());\n";
 s += "for(var tz=0;tz<nz;tz++){var tp=temporary.getStack().getProcessor(tz+1);for(var tk=0;tk<wh;tk++)tp.setf(tk,A[tz*wh+tk]);}\n";
 s += "var dir=String(NR_Q_CFG.terminalDir);\n";
 s += "var repaired=nrNativeRepair(String(NR_Q_CFG.root),raw,temporary,String(NR_Q_CFG.terminalHigh),dir);\n";
 s += "temporary.close();\n";
 s += "if(repaired===null||repaired.getWidth()!=w||repaired.getHeight()!=h||repaired.getStackSize()!=nz)throw new Error('Native repair output dimensions mismatch');\n";
 s += "var modified=[];for(var ti=0;ti<=n;ti++)modified[ti]=false;\n";
 s += "for(var tz=0;tz<nz;tz++){var tp=repaired.getStack().getProcessor(tz+1);for(var tk=0;tk<wh;tk++){var p=tz*wh+tk,oldID=A[p],newID=tp.getf(tk)|0;if(newID<0||newID>n||(!oldID&&newID))throw new Error('Invalid terminal label');if(oldID!==newID){if(oldID)modified[oldID]=true;if(newID)modified[newID]=true;A[p]=newID;}}}\n";
 s += "repaired.close();\n";
 s += "var auditBytes=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(dir+'SL3D_Repair_Review.json'));\n";
 s += "var repairAudit=JSON.parse(String(new java.lang.String(auditBytes,'UTF-8'))),idMap=repairAudit.id_map;\n";
 s += "for(var lp=0;lp<L.length;lp++){var li=L[lp];if(idMap[String(li)]!==undefined)L[lp]=idMap[String(li)];}\n";

 s += "for(var ti=1;ti<=n;ti++)if(modified[ti])F[ti]+='|LOCAL_TERMINAL_OR_CAP_REPAIR_REVIEW';\n";

 s += " var out=IJ.createImage('Map_Nuc_QuantMask','16-bit black',w,h,nz);out.setCalibration(cal.copy());\n";
 s += " var counts=[],xs=[],ys=[],zs=[],surf=[],dsets=[],qsets=[],zc=[],lastZ=[];\n";
 s += " for(var i=0;i<=n;i++){counts[i]=xs[i]=ys[i]=zs[i]=surf[i]=zc[i]=0;lastZ[i]=-1;dsets[i]=new java.util.HashSet();qsets[i]=new java.util.HashSet();}\n";
 s += " var sx=cal.pixelWidth,sy=cal.pixelHeight,sz=cal.pixelDepth,vv=sx*sy*sz;\n";
 s += " for(var z=0;z<nz;z++){var op=out.getStack().getProcessor(z+1);for(var y=0;y<h;y++)for(var x=0;x<w;x++){\n";
 s += "  var p=z*wh+y*w+x,di=L[p],id=A[p];if(di)dsets[di].add(y*w+x);op.setf(y*w+x,id);if(!id)continue;\n";
 s += "  counts[id]++;xs[id]+=x;ys[id]+=y;zs[id]+=z+1;qsets[id].add(y*w+x);if(lastZ[id]!==z){lastZ[id]=z;zc[id]++;}\n";
 s += "  if(x===0||A[p-1]!==id)surf[id]+=sy*sz;if(x===w-1||A[p+1]!==id)surf[id]+=sy*sz;\n";
 s += "  if(y===0||A[p-w]!==id)surf[id]+=sx*sz;if(y===h-1||A[p+w]!==id)surf[id]+=sx*sz;\n";
 s += "  if(z===0||A[p-wh]!==id)surf[id]+=sx*sy;if(z===nz-1||A[p+wh]!==id)surf[id]+=sx*sy;\n";
 s += " }}\n";
 s += "var detectCounts=[],detectMax=[],detectXY=[],detectZ=[];for(var di=0;di<=n;di++){detectCounts[di]=detectMax[di]=0;detectXY[di]=detectZ[di]=false;}\n";
 s += "for(var dz=0;dz<nz;dz++){var perSlice=[];for(var di=0;di<=n;di++)perSlice[di]=0;for(var dk=0;dk<wh;dk++){var di=L[dz*wh+dk];if(!di)continue;detectCounts[di]++;perSlice[di]++;var dx=dk%w,dy=Math.floor(dk/w);if(dx==0||dy==0||dx==w-1||dy==h-1)detectXY[di]=true;if(dz==0||dz==nz-1)detectZ[di]=true;}for(var di=1;di<=n;di++)detectMax[di]=Math.max(detectMax[di],perSlice[di]);}\n";
 s += " var rt=new RT();for(var i=1;i<=n;i++){var vol=counts[i]*vv;rt.incrementCounter();rt.addValue('New_ID',i);rt.addValue('Quant_Area_Px',qsets[i].size());rt.addValue('Quant_Voxel_Count',counts[i]);rt.addValue('Detect_Area_Px',dsets[i].size());rt.addValue('Area_Factor',dsets[i].size()?qsets[i].size()/dsets[i].size():0);rt.addValue('X',counts[i]?xs[i]/counts[i]:NaN);rt.addValue('Y',counts[i]?ys[i]/counts[i]:NaN);rt.addValue('Z',counts[i]?zs[i]/counts[i]:NaN);rt.addValue('Surface_um2',surf[i]);rt.addValue('Sphericity',surf[i]?Math.pow(Math.PI,1/3)*Math.pow(6*vol,2/3)/surf[i]:NaN);rt.addValue('Z_Count',zc[i]);rt.addValue('Boundary_QC',F[i]);rt.addValue('Detect_Voxel_Count',detectCounts[i]);rt.addValue('Detect_MaxSlice_Px',detectMax[i]);rt.addValue('Detect_XY_Border',detectXY[i]?1:0);rt.addValue('Detect_Z_Border',detectZ[i]?1:0);rt.addValue('Merged_Into_ID',idMap[String(i)]===undefined?-1:idMap[String(i)]);}\n";
 s += " rt.show(NR_Q_CFG.table);out.show();\n";
 s += "})();\n";
 return s;
}

function nrJSString(value) {
    value=replace(value,"\\","\\\\");
    value=replace(value,"'","\\'");
    return "'"+value+"'";
}

function nrPrepareDetectionCopy() {
 selectWindow("Nuc_Raw");
 call("java.lang.System.setProperty","sl3dv2.root",nrPackageRoot);
 call("java.lang.System.setProperty","sl3dv2.rawID",""+getImageID());
 call("java.lang.System.setProperty","sl3dv2.blockUm",d2s(nrLocalBlockUm,16));
 call("java.lang.System.setProperty","sl3dv2.gamma",d2s(nrLocalGamma,16));
 call("java.lang.System.setProperty","sl3dv2.output",fileOutDir);
 eval("script",File.openAsString(nrPackageRoot+"support/normalize.js"));
 if(!isOpen("Nuc_Detection_LocalNorm"))exit("Local normalization did not return an image.");
}
